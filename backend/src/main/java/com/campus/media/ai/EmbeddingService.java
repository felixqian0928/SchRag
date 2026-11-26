package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import org.springframework.stereotype.Service;

/**
 * 向量化入口：按配置选择远端 embedding 或本地哈希向量，调用方只依赖本类。
 */
@Service
public class EmbeddingService implements EmbeddingClient {

    private final EmbeddingClient delegate;

    public EmbeddingService(AppProperties properties, LocalHashingEmbeddingClient local) {
        String provider = properties.getAi().getEmbedding().getProvider();
        this.delegate = "remote".equalsIgnoreCase(provider)
                ? new RemoteEmbeddingClient(properties, local)
                : local;
    }

    @Override
    public float[] embed(String text) {
        return delegate.embed(text);
    }

    @Override
    public int dim() {
        return delegate.dim();
    }

    @Override
    public String model() {
        return delegate.model();
    }
}
