# Build stage
FROM maven:3.9.11-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B package -DskipTests

# Runtime stage
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
        python3 \
        python3-venv \
        ffmpeg \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN python3 -m venv /opt/venv \
    && /opt/venv/bin/pip install --no-cache-dir --upgrade pip \
    && /opt/venv/bin/pip install --no-cache-dir -r requirements.txt

COPY --from=builder /build/target/stt-app-1.0.0.jar /app/stt-app.jar
COPY scripts/transcribe.py /app/scripts/transcribe.py

ENV STT_PYTHON=/opt/venv/bin/python
ENV STT_SCRIPT_PATH=/app/scripts/transcribe.py
ENV STT_LANGUAGE=cs
ENV STT_MODEL=small

ENTRYPOINT ["java", "-jar", "/app/stt-app.jar"]
CMD ["--help"]
