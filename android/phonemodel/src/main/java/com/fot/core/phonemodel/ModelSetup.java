package com.fot.core.phonemodel;

import android.os.Bundle;
import java.util.Objects;

/** Which file runs, and on what. */
public final class ModelSetup {
    public final String path;
    /** Where the library keeps the programs that it prepared for the graphics chip. */
    public final String cache;
    public final boolean gpu;

    public ModelSetup(String path, String cache, boolean gpu) {
        this.path = path;
        this.cache = cache;
        this.gpu = gpu;
    }

    void write(Bundle b) {
        b.putString("path", path);
        b.putString("cache", cache);
        b.putBoolean("gpu", gpu);
    }

    static ModelSetup read(Bundle b) {
        return new ModelSetup(b.getString("path", ""), b.getString("cache", ""), b.getBoolean("gpu"));
    }

    @Override public boolean equals(Object o) {
        return o instanceof ModelSetup && ((ModelSetup) o).path.equals(path) && ((ModelSetup) o).cache.equals(cache) && ((ModelSetup) o).gpu == gpu;
    }

    @Override public int hashCode() { return Objects.hash(path, cache, gpu); }
}
