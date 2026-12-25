# Build context: enterprise-workflow-agent/ (matches docker-compose.yml, railway.toml, and render.yaml)

# Stage 1: Maven Build (Java 21)
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY backend/pom.xml ./pom.xml
RUN mvn -B dependency:go-offline

COPY backend/src ./src
RUN mvn -B clean package -DskipTests \
    && JAR_FILE=$(find target -maxdepth 1 -type f -name '*.jar' ! -name '*-plain.jar' ! -name 'original-*.jar' | head -n 1) \
    && cp "$JAR_FILE" /build/app.jar

# Stage 2: Minimal JRE Runtime (Java 21)
FROM eclipse-temurin:21-jre-alpine AS runtime
RUN apk add --no-cache curl fontconfig ttf-dejavu \
    && addgroup -S ewa \
    && adduser -S ewa -G ewa

WORKDIR /app
RUN mkdir -p /app/storage/uploads /app/data /tmp/ewa-storage \
    && chown -R ewa:ewa /app /tmp/ewa-storage

COPY --from=builder --chown=ewa:ewa /build/app.jar /app/app.jar

USER ewa

ENV PORT=8080 \
    JAVA_OPTS="-Djava.awt.headless=true"

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=5 \
    CMD curl -sf "http://localhost:${PORT}/api/v1/health" || exit 1

# Respects JAVA_TOOL_OPTIONS automatically (e.g. Render Free 512MB RAM tuning in render.yaml)
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -Dserver.port=${PORT} -jar /app/app.jar"]
