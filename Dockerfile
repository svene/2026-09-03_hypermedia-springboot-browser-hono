# syntax=docker/dockerfile:1

##### Stage 1: Build the browser bundle (esbuild -> hx-hono.js, minified) #####
FROM node:22-alpine AS frontend-build
WORKDIR /app

COPY package.json package-lock.json* ./
RUN npm ci

COPY tsconfig*.json ./
COPY src ./src
# Produces /app/src/main/resources/static/js/hono/hx-hono.js
RUN npm run build:prod

##### Stage 2: Build the JAR with Maven #####
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Cache dependencies separately from source for faster rebuilds
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src

# Bring in the browser bundle produced above — the host build context doesn't
# have it (it's git-ignored). IMPORTANT: no "clean" here, or this file gets wiped
# before packaging.
COPY --from=frontend-build /app/src/main/resources/static/js/hono/hx-hono.js ./src/main/resources/static/js/hono/hx-hono.js

RUN mvn -B package -DskipTests

##### Stage 3: Runtime on a plain JRE 21 #####
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
