package com.fot.core.phonemodel;

import android.os.Bundle;

/** One question. It stands alone: the model remembers nothing of an earlier one. */
public final class ModelQuestion {
    public final String system;
    public final String user;
    /** The tools as a JSON list, or empty. */
    public final String tools;
    /** Calls that ran before: a JSON list of objects with tool, args and result, or empty. */
    public final String turns;
    /** What the model reads after these calls. */
    public final String then;
    /** The most tokens that the model may write. */
    public final int output;
    /** Another question follows soon, so the next engine is worth its memory. */
    public final boolean more;

    public ModelQuestion(String system, String user, String tools, String turns, String then, int output, boolean more) {
        this.system = system;
        this.user = user;
        this.tools = tools;
        this.turns = turns;
        this.then = then;
        this.output = output;
        this.more = more;
    }

    void write(Bundle b) {
        b.putString("system", system);
        b.putString("user", user);
        b.putString("tools", tools);
        b.putString("turns", turns);
        b.putString("then", then);
        b.putInt("output", output);
        b.putBoolean("more", more);
    }

    static ModelQuestion read(Bundle b) {
        return new ModelQuestion(b.getString("system", ""), b.getString("user", ""), b.getString("tools", ""), b.getString("turns", ""), b.getString("then", ""), b.getInt("output"), b.getBoolean("more"));
    }
}
