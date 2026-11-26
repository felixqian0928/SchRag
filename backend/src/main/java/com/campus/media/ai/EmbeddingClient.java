package com.campus.media.ai;

public interface EmbeddingClient {

    float[] embed(String text);

    int dim();

    String model();
}
