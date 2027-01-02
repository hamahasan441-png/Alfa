package com.fot.core.phonemodel;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CancellationException;
import java.util.function.IntConsumer;

/**
 * A GGUF file on llama.cpp, on the processor of the phone. The file stays open between questions, and so does what the
 * model has read: the next step of an agent repeats nearly all of the one before.
 */
final class LlamaRunner implements ModelRunner {
    /** More would cost memory that a phone rarely has. */
    private static final int MOST_TOKENS = 8192;
    private static final long ANSWER_NS = 300_000_000_000L;
    private static boolean loaded;

    private long engine;
    private ModelSetup ready;
    private long loadMs;
    private volatile boolean stopped;

    private static synchronized void library() {
        if (loaded) return;
        System.loadLibrary("alfa-gguf");
        loaded = true;
    }

    @Override public void prepare(ModelSetup setup) {
        if (engine != 0 && setup.equals(ready)) return;
        close();
        library();
        cancel(stopped);
        long start = System.nanoTime();
        engine = load(bytes(setup.path), threads());
        ready = setup;
        loadMs = (System.nanoTime() - start) / 1_000_000;
    }

    @Override public ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters) {
        stopped = false;
        try {
            prepare(setup);
            if (stopped) return ModelAnswer.of(ModelAnswer.State.STOPPED, "");
            cancel(false);
            long load = loadMs;
            loadMs = 0;
            long start = System.nanoTime();
            int[] tokens = new int[1];
            byte[] text = answer(engine, bytes(question.system), bytes((question.user + "\n\n" + question.then).trim()), question.output, MOST_TOKENS, tokens, n -> {
                characters.accept(n);
                if (stopped || System.nanoTime() - start > ANSWER_NS) cancel(true);
            });
            return new ModelAnswer(ModelAnswer.State.DONE, new String(text, StandardCharsets.UTF_8), tokens[0], load, (System.nanoTime() - start) / 1_000_000);
        } catch (CancellationException x) {
            return stopped ? ModelAnswer.of(ModelAnswer.State.STOPPED, "") : ModelAnswer.of(ModelAnswer.State.FAILED, "The model did not finish its answer within 5 minutes.");
        } catch (IllegalArgumentException x) {
            return ModelAnswer.of(ModelAnswer.State.TOO_LONG, "");
        } catch (RuntimeException | Error x) {
            close();
            return ModelAnswer.of(ModelAnswer.State.FAILED, x.getClass().getSimpleName() + ": " + x.getMessage());
        }
    }

    /** The fast cores only. With the slow ones too, the fast ones would wait for them at every step. */
    static int threads() {
        int cores = Runtime.getRuntime().availableProcessors();
        int[] speed = new int[cores];
        int slow = Integer.MAX_VALUE, fast = 0;
        for (int i = 0; i < cores; i++) {
            try {
                speed[i] = Integer.parseInt(new String(Files.readAllBytes(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq").toPath()), StandardCharsets.US_ASCII).trim());
            } catch (IOException | RuntimeException x) { return Math.max(1, Math.min(4, cores)); }
            slow = Math.min(slow, speed[i]);
            fast = Math.max(fast, speed[i]);
        }
        int many = 0;
        for (int s : speed) if (s > slow || slow == fast) many++;
        return Math.max(2, Math.min(6, many));
    }

    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    @Override public void cancel() {
        stopped = true;
        synchronized (LlamaRunner.class) { if (loaded) cancel(true); }
    }

    @Override public void close() {
        long e = engine;
        engine = 0;
        ready = null;
        if (e != 0) free(e);
    }

    private static native long load(byte[] path, int threads);
    private static native byte[] answer(long engine, byte[] system, byte[] user, int output, int limit, int[] used, IntConsumer heard);
    private static native void cancel(boolean on);
    private static native void free(long engine);
}
