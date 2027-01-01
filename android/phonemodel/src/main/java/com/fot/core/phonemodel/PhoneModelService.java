package com.fot.core.phonemodel;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** The process of the model. It lives while {@link PhoneModelClient} is bound to it, and it never opens the network. */
public final class PhoneModelService extends Service {
    static final int ASK = 1;
    static final int CANCEL = 2;
    static final int STARTED = 3;
    static final int WRITTEN = 4;
    static final int ANSWER = 5;

    /** Tests put a runner without a model here. */
    static Supplier<ModelRunner> runners = LiteRtRunner::new;

    /** All native calls happen on this thread, one after the other. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> new Thread(r, "phone-model"));
    private ModelRunner runner;
    private volatile int newest;

    @Override public void onCreate() {
        super.onCreate();
        runner = runners.get();
    }

    @Override public IBinder onBind(Intent intent) {
        return new Messenger(new Handler(Looper.getMainLooper(), this::handle)).getBinder();
    }

    private boolean handle(Message m) {
        if (m.what == CANCEL) {
            // A question that was asked after the cancelled one goes on.
            if (m.arg1 == newest) { newest = 0; runner.cancel(); }
            return true;
        }
        if (m.what != ASK) return false;
        int id = m.arg1;
        Messenger to = m.replyTo;
        Bundle b = m.getData();
        ModelSetup setup = ModelSetup.read(b);
        ModelQuestion question = ModelQuestion.read(b);
        newest = id;
        work.execute(() -> run(id, setup, question, to));
        return true;
    }

    private void run(int id, ModelSetup setup, ModelQuestion question, Messenger to) {
        if (newest != id) return;
        send(to, STARTED, id, Process.myPid(), null);
        long[] last = {-1_000};
        IntConsumer written = n -> {
            // Some steps in a second are enough to see that it works.
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - last[0] < 300) return;
            last[0] = now;
            send(to, WRITTEN, id, n, null);
        };
        ModelAnswer answer;
        try { answer = runner.ask(setup, question, written); } catch (Throwable x) { answer = LiteRtRunner.failure(x); }
        Bundle b = new Bundle();
        answer.write(b);
        send(to, ANSWER, id, 0, b);
        // The next engine is made while FOT runs the tools that the model asked for.
        if (question.more && answer.state == ModelAnswer.State.DONE && newest == id) try { runner.prepare(setup); } catch (Throwable x) { runner.close(); }
    }

    private static void send(Messenger to, int what, int id, int number, Bundle data) {
        Message m = Message.obtain(null, what, id, number);
        if (data != null) m.setData(data);
        try { to.send(m); } catch (RemoteException ignored) { /* FOT is gone, and Android ends this service next. */ }
    }

    @Override public void onDestroy() {
        newest = 0;
        runner.cancel();
        work.execute(runner::close);
        work.shutdown();
        super.onDestroy();
    }
}
