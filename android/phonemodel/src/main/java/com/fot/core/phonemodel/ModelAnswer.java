package com.fot.core.phonemodel;

import android.os.Bundle;

/** What came of one question. */
public final class ModelAnswer {
    public enum State {
        /** {@link #text} is what the model wrote. */
        DONE,
        /** The question did not fit into the model. */
        TOO_LONG,
        /** The library said that it cannot go on. {@link #text} is its reason. */
        FAILED,
        /** Android ended the process of the model, or its library crashed. */
        DIED,
        /** Nothing came for too long. */
        SILENT,
        /** The owner stopped it. */
        STOPPED,
    }

    public final State state;
    public final String text;
    /** Tokens of the question and the answer together, or 0 when the library did not say. */
    public final int tokens;
    /** Until the model was ready, and from then to the end of its answer. */
    public final long loadMs;
    public final long answerMs;

    public ModelAnswer(State state, String text, int tokens, long loadMs, long answerMs) {
        this.state = state;
        this.text = text;
        this.tokens = tokens;
        this.loadMs = loadMs;
        this.answerMs = answerMs;
    }

    static ModelAnswer of(State state, String text) { return new ModelAnswer(state, text, 0, 0, 0); }

    void write(Bundle b) {
        b.putString("state", state.name());
        b.putString("text", text);
        b.putInt("tokens", tokens);
        b.putLong("load", loadMs);
        b.putLong("answer", answerMs);
    }

    static ModelAnswer read(Bundle b) {
        return new ModelAnswer(State.valueOf(b.getString("state", State.FAILED.name())), b.getString("text", ""), b.getInt("tokens"), b.getLong("load"), b.getLong("answer"));
    }
}
