FROM node:22-bookworm-slim AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit && npm run vendor
COPY frontend/index.html frontend/crm.html ./
COPY frontend/app ./app
COPY frontend/assets ./assets

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY --from=frontend /build/frontend /build/frontend
COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
RUN mvn -B -f backend/pom.xml verify

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/backend/target/propflow-1.0.0.jar /app/propflow.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/propflow.jar"]
