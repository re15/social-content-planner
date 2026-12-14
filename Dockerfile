# Single image: React build is bundled into the Spring Boot jar and served from the same origin.

# 1) Build the frontend
FROM node:22-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# 2) Build the backend (tests run in CI, not here)
FROM eclipse-temurin:17-jdk AS backend
WORKDIR /app/backend
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/gradle ./gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY backend/src ./src
COPY --from=frontend /app/frontend/dist ./src/main/resources/static
RUN ./gradlew --no-daemon bootJar -x test

# 3) Small runtime image, non-root user.
#    Fonts are needed because image processing (ImageIO/Java2D) draws the demo images.
FROM eclipse-temurin:17-jre-alpine
RUN apk add --no-cache fontconfig ttf-dejavu \
    && addgroup -S app && adduser -S app -G app \
    && mkdir -p /app/data/media && chown -R app:app /app/data
WORKDIR /app
COPY --from=backend /app/backend/build/libs/*.jar app.jar
USER app
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Djava.awt.headless=true" \
    STORAGE_LOCAL_DIR=/app/data/media
VOLUME /app/data
EXPOSE 8094
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD wget -qO- http://localhost:${PORT:-8094}/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
