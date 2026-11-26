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
COPY --from=build /build/target/campus-media.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
