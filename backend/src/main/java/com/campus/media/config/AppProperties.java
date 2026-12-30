package com.campus.media.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Storage storage = new Storage();
    private Bootstrap bootstrap = new Bootstrap();
    private Ai ai = new Ai();
    private Cache cache = new Cache();

    @Data
    public static class Jwt {
        private String secret;
        private int ttlHours = 168;
    }

    @Data
    public static class Storage {
        /** 素材文件根目录，可用绝对路径或相对启动目录的路径 */
        private String root = "./data/uploads";
    }

    @Data
    public static class Bootstrap {
        /** 首次启动时自动创建 超级管理员/管理员/学生 三个初始账号 */
        private boolean enabled = true;
        /** 是否灌入一个演示活动与工作节点 */
        private boolean demoData = true;
    }

    @Data
    public static class Cache {
        /** Redis 开关；关闭或连接失败时全部读写直接退回数据库 */
        private boolean enabled = true;
    }

    @Data
    public static class Ai {
        /** AI 总开关，关闭后所有 AI 接口返回"未启用"，业务流程不受影响 */
        private boolean enabled = true;
        private String baseUrl;
        private String apiKey;
        private String chatModel = "deepseek-chat";
        private int timeoutSeconds = 60;
        private Vision vision = new Vision();
        private Embedding embedding = new Embedding();
        private Rag rag = new Rag();
        private Video video = new Video();

        @Data
        public static class Vision {
            private String baseUrl;
            private String apiKey;
            private String model = "qwen3-vl-plus";
        }

        @Data
        public static class Video {
            /** JCodec 解不了的编码（H.265/AV1/ProRes 等）用这两个命令行工具兜底，留空则只用 JCodec */
            private String ffmpeg = "ffmpeg";
            private String ffprobe = "ffprobe";
        }

        @Data
        public static class Embedding {
            /** local 本地哈希向量（离线可用） / remote OpenAI 兼容 embedding 接口 */
            private String provider = "local";
            private String baseUrl;
            private String apiKey;
            private String model = "text-embedding-v3";
            private int dim = 512;
        }

        @Data
        public static class Rag {
            /** db=数据库向量表 + 内存余弦；chroma=Python FastAPI + Chroma 微服务 */
            private String provider = "db";
            private String baseUrl = "http://127.0.0.1:8000";
            private int timeoutSeconds = 20;
            private int topK = 6;
            private int chunkSize = 400;
        }
    }
}
