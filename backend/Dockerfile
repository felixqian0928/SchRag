# 构建后用 JRE 运行；时区固定为东八区，避免 DATETIME 偏移
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
ENV TZ=Asia/Shanghai
# ffmpeg/ffprobe：JCodec 只能解 H.264，H.265(HEVC)/AV1 等手机常见编码要靠 ffmpeg 兜底抽帧。
# 官方 archive.ubuntu.com 在本机只有 ~135 KB/s 且偶发 502，换阿里云镜像（网络好的环境可去掉 sed 那两行）
RUN sed -i -e 's|http://archive.ubuntu.com/ubuntu|https://mirrors.aliyun.com/ubuntu|g' \
           -e 's|http://security.ubuntu.com/ubuntu|https://mirrors.aliyun.com/ubuntu|g' \
           /etc/apt/sources.list.d/ubuntu.sources \
    && apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /build/target/campus-media.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
