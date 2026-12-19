# UniService for BREWSERVE: one image holds the website and the server (the jar serves the built pages itself).
#   docker compose -f docker-compose.brewserve.yml --env-file .env.production up -d --build
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS jar
WORKDIR /src
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN mvn -q -B -DskipTests package && cp target/backend-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd -r -u 10001 -m app && mkdir -p /data/uploads && chown -R app:app /data
USER app
WORKDIR /app
COPY --from=jar /app.jar /app/uniservice.jar
ENV SERVER_PORT=8080 \
    APP_UPLOADS_DIR=/data/uploads \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
VOLUME /data
EXPOSE 8080
# A public endpoint that reads the database, so "healthy" means the server and the database both answer.
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=6 \
  CMD curl -fs -o /dev/null http://localhost:8080/api/careers/vacancies || exit 1
ENTRYPOINT ["java", "-jar", "/app/uniservice.jar"]
