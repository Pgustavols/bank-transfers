# syntax=docker/dockerfile:1

# --- Build ---
# A imagem do Maven ja traz o JDK 21; o build nao depende do Maven instalado
# na maquina. O resultado e o fat jar do Spring Boot.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# Copia primeiro so o pom para aproveitar o cache do Docker nas dependencias:
# mudar o codigo nao baixa tudo de novo.
COPY pom.xml .
RUN mvn -B -q -DskipTests dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# --- Runtime ---
# JRE Alpine: imagem pequena, com busybox wget para o healthcheck.
FROM eclipse-temurin:21-jre-alpine

# Usuario sem privilegios, com UID/GID fixos para o Kubernetes/Compose
# conseguirem aplicar securityContext/runAsUser.
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app

WORKDIR /app
# --chown copia o jar ja com o dono certo, sem uma camada extra de chown.
COPY --from=build --chown=10001:10001 /workspace/target/*.jar /app/app.jar

USER 10001:10001

# Em container a app precisa escutar em 0.0.0.0 (o padrao local e loopback).
ENV SERVER_ADDRESS=0.0.0.0
ENV SERVER_PORT=8080
EXPOSE 8080

# O Actuator responde em /actuator/health sem autenticacao (ver SecurityConfig).
HEALTHCHECK --interval=15s --timeout=3s --start-period=45s --retries=5 \
    CMD wget -q -O /dev/null "http://127.0.0.1:${SERVER_PORT}/actuator/health" || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
