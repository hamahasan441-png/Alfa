package com.fot.core.phonemodel;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import java.util.Arrays;
import java.util.function.IntConsumer;
import java.util.function.BooleanSupplier;

/**
 * Asks the model in its own process, one question at a time. The process stays for a while after an answer, because a new
 * engine takes seconds, and then gives its memory back.
 */
public final class PhoneModelClient {
    private static final int LIVE_MS = 1_000;
    /** The longest time without a sign of life: loading for the first time prepares the programs of the graphics chip. */
    private static final long SILENT_MS = 180_000;
    private static final long KEEP_MS = 90_000;

    /** The library exists for 64-bit ARM processors only. */
    public static boolean supported() {
        return Arrays.asList(Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a") && Process.is64Bit();
    }

    private final Context context;
    private final long silentMs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger replies = new Messenger(new Handler(Looper.getMainLooper(), this::handle));
    private final Object asking = new Object();
    private final Object lock = new Object();
    private final Runnable leave = this::close;

    // All of these belong to the lock.
    private ServiceConnection connection;
    private Messenger service;
    private int pid;
    private int number;
    private boolean running;
    private long heardMs;
    private ModelAnswer answer;
    private IntConsumer characters;

    public PhoneModelClient(Context context) { this(context, SILENT_MS); }

    PhoneModelClient(Context context, long silentMs) {
        this.context = context.getApplicationContext();
        this.silentMs = silentMs;
    }

    /** Blocks until the model answered, or until it is clear that it will not. Never from the main thread. */
    public ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters) {
        return ask(setup, question, characters, () -> false);
    }

    public ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters, BooleanSupplier stopped) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("The model answers after seconds.");
        synchronized (asking) {
            main.removeCallbacks(leave);
            synchronized (lock) {
                number++;
                answer = null;
                running = true;
                this.characters = characters;
                heardMs = SystemClock.elapsedRealtime();
                try {
                    // A stop may arrive between registering the closer and entering this method.
                    if (stopped.getAsBoolean()) return end(ModelAnswer.of(ModelAnswer.State.STOPPED, ""));
                    if (connection == null && !bind()) return end(ModelAnswer.of(ModelAnswer.State.FAILED, "Android did not start the process of the model."));
                    boolean sent = false;
                    while (answer == null) {
                        if (service != null && !sent) { sent = true; send(setup, question); continue; }
                        if (SystemClock.elapsedRealtime() - heardMs > silentMs) {
                            // A library that hangs does not end by itself, and its memory is large.
                            if (pid != 0 && pid != Process.myPid()) Process.killProcess(pid);
                            unbind();
                            return end(ModelAnswer.of(ModelAnswer.State.SILENT, ""));
                        }
                        lock.wait(LIVE_MS);
                    }
                    return end(answer);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    cancel();
                    return end(ModelAnswer.of(ModelAnswer.State.STOPPED, ""));
                }
            }
        }
    }

    private ModelAnswer end(ModelAnswer a) {
        running = false;
        characters = null;
        main.postDelayed(leave, KEEP_MS);
        return a;
    }

    private void send(ModelSetup setup, ModelQuestion question) {
        Message m = Message.obtain(null, PhoneModelService.ASK, number, 0);
        Bundle b = new Bundle();
        setup.write(b);
        question.write(b);
        m.setData(b);
        m.replyTo = replies;
        try { service.send(m); } catch (RemoteException x) { died(); }
    }

    /** Ends the question that runs now. {@link #ask} returns at once, and the process stops as soon as its library lets it. */
    public void cancel() {
        synchronized (lock) {
            if (!running || answer != null) return;
            answer = ModelAnswer.of(ModelAnswer.State.STOPPED, "");
            if (service != null) try { service.send(Message.obtain(null, PhoneModelService.CANCEL, number, 0)); } catch (RemoteException ignored) { /* It is gone already. */ }
            lock.notifyAll();
        }
    }

    /** Lets the process of the model go, unless a question runs. */
    public void close() {
        synchronized (lock) { if (!running) unbind(); }
    }

    private boolean handle(Message m) {
        synchronized (lock) {
            if (m.arg1 != number || !running) return true;
            heardMs = SystemClock.elapsedRealtime();
            if (m.what == PhoneModelService.STARTED) pid = m.arg2;
            if (m.what == PhoneModelService.WRITTEN && characters != null) characters.accept(m.arg2);
            if (m.what == PhoneModelService.ANSWER && answer == null) { answer = ModelAnswer.read(m.getData()); lock.notifyAll(); }
        }
        return true;
    }

    private boolean bind() {
        ServiceConnection c = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                synchronized (lock) { if (connection == this) { service = new Messenger(binder); lock.notifyAll(); } }
            }
            @Override public void onServiceDisconnected(ComponentName name) { gone(this); }
            @Override public void onBindingDied(ComponentName name) { gone(this); }
            @Override public void onNullBinding(ComponentName name) { gone(this); }
        };
        connection = c;
        boolean bound = false;
        try { bound = context.bindService(new Intent(context, PhoneModelService.class), c, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT); } catch (SecurityException ignored) { /* Told below. */ }
        if (!bound) unbind();
        return bound;
    }

    private void gone(ServiceConnection c) {
        synchronized (lock) { if (connection == c) died(); }
    }

    /** Android would start the process again by itself. FOT starts it with the next question, perhaps on the processor. */
    private void died() {
        unbind();
        if (running && answer == null) { answer = ModelAnswer.of(ModelAnswer.State.DIED, ""); lock.notifyAll(); }
    }

    private void unbind() {
        ServiceConnection c = connection;
        connection = null;
        service = null;
        pid = 0;
        if (c != null) try { context.unbindService(c); } catch (IllegalArgumentException ignored) { /* Android has let it go already. */ }
    }
}
