FROM maven:3.9-eclipse-temurin-21 AS builder
    
WORKDIR /build
COPY pom.xml ./
RUN mvn dependency:go-offline -q

COPY src ./src
RUN mvn package -DskipTests -q

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app
RUN apk add --no-cache postgresql-client
COPY --from=builder /build/target/*.jar app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
EXPOSE 9090

ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
