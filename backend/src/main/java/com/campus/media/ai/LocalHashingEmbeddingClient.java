package com.campus.media.ai;

import com.campus.media.config.AppProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地哈希向量（离线可用）：中日韩字符取二元组 + 拉丁词切分，用带符号的哈希技巧映射到固定维度并做 L2 归一化。
 * 优点是零依赖、确定性、可离线跑通检索；语义精度不如云端 embedding，
 * 配置 app.ai.embedding.provider=remote 即可切到真实向量模型。
 */
@Component
public class LocalHashingEmbeddingClient implements EmbeddingClient {

    private final int dim;

    public LocalHashingEmbeddingClient(AppProperties properties) {
        this.dim = Math.max(64, properties.getAi().getEmbedding().getDim());
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[dim];
        for (String token : tokenize(text)) {
            int hash = token.hashCode();
            int index = Math.floorMod(hash, dim);
            float sign = (hash & 0x10000) == 0 ? 1f : -1f;
            vector[index] += sign;
        }
        double norm = 0;
        for (float value : vector) {
            norm += value * value;
        }
        if (norm > 0) {
            float scale = (float) (1d / Math.sqrt(norm));
            for (int i = 0; i < dim; i++) {
                vector[i] *= scale;
            }
        }
        return vector;
    }

    @Override
    public int dim() {
        return dim;
    }

    @Override
    public String model() {
        return "local-hash-" + dim;
    }

    private List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        String lower = text.toLowerCase();
        StringBuilder latin = new StringBuilder();
        List<Character> cjkRun = new ArrayList<>();
        for (char ch : lower.toCharArray()) {
            if (isCjk(ch)) {
                flushLatin(latin, tokens);
                cjkRun.add(ch);
            } else if (Character.isLetterOrDigit(ch)) {
                flushCjk(cjkRun, tokens);
                latin.append(ch);
            } else {
                flushLatin(latin, tokens);
                flushCjk(cjkRun, tokens);
            }
        }
        flushLatin(latin, tokens);
        flushCjk(cjkRun, tokens);
        return tokens;
    }

    private void flushLatin(StringBuilder buffer, List<String> tokens) {
        if (buffer.length() > 0) {
            tokens.add(buffer.toString());
            buffer.setLength(0);
        }
    }

    private void flushCjk(List<Character> run, List<String> tokens) {
        if (run.isEmpty()) {
            return;
        }
        if (run.size() == 1) {
            tokens.add(String.valueOf(run.get(0)));
        } else {
            for (int i = 0; i < run.size() - 1; i++) {
                tokens.add("" + run.get(i) + run.get(i + 1));
            }
        }
        run.clear();
    }

    private boolean isCjk(char ch) {
        return ch >= 0x4E00 && ch <= 0x9FFF;
    }
}
