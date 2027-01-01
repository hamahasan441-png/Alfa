package com.fot.core.phonemodel;

import android.os.SystemClock;
import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Content;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.LogSeverity;
import com.google.ai.edge.litertlm.Message;
import com.google.ai.edge.litertlm.MessageCallback;
import com.google.ai.edge.litertlm.SamplerConfig;
import com.google.ai.edge.litertlm.ThinkingConfig;
import com.google.ai.edge.litertlm.ToolCall;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * A model file on LiteRT-LM of Google, with one new engine for every question.
 *
 * <p>LFM3 keeps a running state, and in this version a second conversation on the same engine starts from the state that
 * the first one left (LiteRT-LM issue 3165). The settings follow Google's sample offline_planner, which runs the same file.
 */
final class LiteRtRunner implements ModelRunner {
    private static final long ANSWER_MS = 300_000;
    private static final long STOP_MS = 10_000;
    private static final long LOOK_MS = 200;
    private static final ThinkingConfig NO_THINKING = new ThinkingConfig(false);

    private Engine engine;
    private ModelSetup ready;
    private long loadMs;
    private volatile boolean cancelled;

    @Override public void prepare(ModelSetup setup) {
        if (engine != null && setup.equals(ready)) return;
        close();
        // The library would write parts of the question into the log of the phone.
        Engine.Companion.setNativeMinLogSeverity(LogSeverity.ERROR);
        new File(setup.cache).mkdirs();
        long start = SystemClock.elapsedRealtime();
        Engine e = new Engine(new EngineConfig(setup.path, setup.gpu ? new Backend.GPU() : new Backend.CPU(), null, null, null, null, setup.cache));
        try {
            e.initialize();
        } catch (RuntimeException | Error x) {
            try { e.close(); } catch (RuntimeException ignored) { /* The first problem is the one to tell. */ }
            throw x;
        }
        engine = e;
        ready = setup;
        loadMs = SystemClock.elapsedRealtime() - start;
    }

    @Override public ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters) {
        cancelled = false;
        Conversation conversation = null;
        try {
            prepare(setup);
            if (cancelled) return ModelAnswer.of(ModelAnswer.State.STOPPED, "");
            // The answer tells how long this question waited for an engine, also when it was made before.
            long load = loadMs;
            Map<String, Object> tools = question.tools.isEmpty() ? Collections.emptyMap() : Collections.singletonMap("tools", JsonParser.parseString(question.tools));
            List<Message> before = before(question);
            conversation = engine.createConversation(new ConversationConfig(
                Contents.Companion.of(question.system), before, Collections.emptyList(),
                // Greedy: the same question on the same phone gets the same answer.
                new SamplerConfig(1, 1.0, 0.0, 0),
                false, null, tools, null, false, question.output, NO_THINKING));
            return answer(conversation, before.isEmpty() ? (question.user + "\n\n" + question.then).trim() : question.then, question.output, load, characters);
        } catch (RuntimeException | Error x) {
            return failure(x);
        } finally {
            if (conversation != null) try { conversation.close(); } catch (RuntimeException ignored) { /* The engine goes next. */ }
            close();
        }
    }

    private ModelAnswer answer(Conversation conversation, String last, int output, long load, IntConsumer characters) {
        long start = SystemClock.elapsedRealtime();
        StringBuffer text = new StringBuffer();
        Throwable[] problem = new Throwable[1];
        CountDownLatch done = new CountDownLatch(1);
        conversation.sendMessageAsync(Message.Companion.user(last), new MessageCallback() {
            @Override public void onMessage(Message message) {
                for (Content c : message.getContents().getContents()) if (c instanceof Content.Text) text.append(((Content.Text) c).getText());
                // The library reads the calls of some models itself. FOT reads them all from one form.
                for (ToolCall call : message.getToolCalls()) text.append(written(call));
                characters.accept(text.length());
            }
            @Override public void onDone() { done.countDown(); }
            @Override public void onError(Throwable x) { problem[0] = x; done.countDown(); }
        }, Collections.emptyMap(), null, null, null, output, NO_THINKING);
        try {
            boolean ended = false;
            while (!ended && !cancelled && SystemClock.elapsedRealtime() - start < ANSWER_MS) ended = done.await(LOOK_MS, TimeUnit.MILLISECONDS);
            if (!ended) {
                conversation.cancelProcess();
                done.await(STOP_MS, TimeUnit.MILLISECONDS);
                return cancelled ? ModelAnswer.of(ModelAnswer.State.STOPPED, "") : ModelAnswer.of(ModelAnswer.State.FAILED, "The model did not finish its answer within " + ANSWER_MS / 60_000 + " minutes.");
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            conversation.cancelProcess();
            return ModelAnswer.of(ModelAnswer.State.STOPPED, "");
        }
        if (problem[0] != null) return failure(problem[0]);
        int tokens = 0;
        try { tokens = conversation.getTokenCount(); } catch (RuntimeException ignored) { /* Only a number to show. */ }
        return new ModelAnswer(ModelAnswer.State.DONE, text.toString(), tokens, load, SystemClock.elapsedRealtime() - start);
    }

    /** The question and the calls that ran, in the form that the template of the model knows. */
    private static List<Message> before(ModelQuestion question) {
        if (question.turns.isEmpty()) return Collections.emptyList();
        List<Message> messages = new ArrayList<>();
        messages.add(Message.Companion.user(question.user));
        for (JsonElement e : JsonParser.parseString(question.turns).getAsJsonArray()) {
            JsonObject turn = e.getAsJsonObject();
            Map<String, Object> args = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> a : turn.getAsJsonObject("args").entrySet()) args.put(a.getKey(), a.getValue().getAsString());
            ToolCall call = new ToolCall(turn.get("tool").getAsString(), args);
            messages.add(Message.Companion.model(Contents.Companion.of(Collections.<Content>emptyList()), Collections.singletonList(call), Collections.emptyMap()));
            messages.add(Message.Companion.tool(Contents.Companion.of(turn.get("result").getAsString())));
        }
        return messages;
    }

    private static String written(ToolCall call) {
        JsonObject o = new JsonObject();
        o.addProperty("name", call.getName());
        o.add("arguments", new Gson().toJsonTree(call.getArguments()));
        return "<tool_call>" + o + "</tool_call>";
    }

    static ModelAnswer failure(Throwable x) {
        String reason = String.valueOf(x.getMessage());
        String low = reason.toLowerCase(Locale.ROOT);
        if (low.contains("too long") || low.contains("maximum number of tokens") || low.contains("max number of tokens")) return ModelAnswer.of(ModelAnswer.State.TOO_LONG, reason);
        return ModelAnswer.of(ModelAnswer.State.FAILED, x.getClass().getSimpleName() + ": " + reason);
    }

    @Override public void cancel() { cancelled = true; }

    @Override public void close() {
        Engine e = engine;
        engine = null;
        ready = null;
        if (e != null) try { e.close(); } catch (RuntimeException ignored) { /* Nothing is left to do with it. */ }
    }
}
