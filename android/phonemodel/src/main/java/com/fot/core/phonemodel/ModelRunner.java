package com.fot.core.phonemodel;

import java.util.function.IntConsumer;

/** Runs a model file. Every call but {@link #cancel} comes from one thread. */
public interface ModelRunner {
    /** Makes an engine ready for the next question. */
    void prepare(ModelSetup setup) throws Exception;

    /** Answers one question. {@code characters} gets how much the model wrote until now. */
    ModelAnswer ask(ModelSetup setup, ModelQuestion question, IntConsumer characters);

    /** Ends the question that runs now, from any thread. */
    void cancel();

    /** Gives the memory back. */
    void close();
}
