# syntax=docker/dockerfile:1.7

FROM maven:3.9-eclipse-temurin-21 AS build

ARG MODULE

WORKDIR /app

COPY . .

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl ${MODULE} -am clean package spring-boot:repackage -DskipTests


FROM eclipse-temurin:21-jre

ARG MODULE

RUN apt-get update \
    && apt-get install -y --no-install-recommends wget \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=build /app/${MODULE}/target/*.jar app.jar

ENTRYPOINT ["java", "-jar", "/app/app.jar"]