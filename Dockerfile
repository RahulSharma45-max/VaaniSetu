# Stage 1: Pinned Maven + JDK 21 builder
FROM maven:3.9.9-eclipse-temurin-21-jammy AS builder
WORKDIR /app

COPY pom.xml .
COPY src ./src
COPY tests ./tests
RUN mvn -B test package

# Stage 2: Pinned JRE 21 runtime
FROM eclipse-temurin:21.0.5_11-jre-jammy
WORKDIR /app

RUN groupadd -r vaanisetu && useradd -r -g vaanisetu vaanisetu
COPY --from=builder /app/target/vaanisetu-1.0.0.jar app.jar
RUN chown -R vaanisetu:vaanisetu /app
USER vaanisetu

EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
