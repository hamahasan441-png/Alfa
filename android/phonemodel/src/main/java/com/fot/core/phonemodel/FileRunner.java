package com.fot.core.phonemodel;

import java.util.Locale;
import java.util.function.IntConsumer;

/** The engine that the kind of a file asks for. Only one is open at a time, for the memory that a model takes. */
final class FileRunner implements ModelRunner {
    private final ModelRunner lite = new LiteRtRunner();
    private final ModelRunner llama = new LlamaRunner();
    private ModelRunner open = lite;

    private ModelRunner of(ModelSetup setup) {
        ModelRunner next = setup.path.toLowerCase(Locale.ROOT).endsWith(".gguf") ? llama : lite;
        if (next != open) { open.close(); open = next; }
        return next;
    }

    @Override public void prepare(ModelSetup setup) throws Exception { of(setup).prepare(setup); }
    @Override public ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters) { return of(setup).ask(setup, question, characters); }
    /** Comes from another thread, perhaps while one engine makes room for the other. */
    @Override public void cancel() { lite.cancel(); llama.cancel(); }
    @Override public void close() { lite.close(); llama.close(); }
}
