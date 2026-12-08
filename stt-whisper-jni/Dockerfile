# Build stage
FROM maven:3.9.11-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B package -DskipTests

# Runtime stage (pure Java + whisper-jni native library)
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
        libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=builder /build/target/stt-whisper-jni-1.0.0.jar /app/stt-whisper-jni.jar

ENV STT_MODEL=small
ENV STT_MODEL_DIR=/models
ENV STT_LANGUAGE=cs

ENTRYPOINT ["java", "-jar", "/app/stt-whisper-jni.jar"]
CMD ["--help"]
