# syntax=docker/dockerfile:1.7

# ── Stage 1: Build ────────────────────────────────────────────────────────────
FROM maven:3.9-eclipse-temurin-17-alpine AS builder

WORKDIR /build

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn dependency:go-offline -q

COPY src ./src
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn clean package -DskipTests -q

# ── Stage 2: JRE mínimo con jlink ────────────────────────────────────────────
FROM eclipse-temurin:17-jdk-alpine AS jre-builder

RUN jlink \
        --add-modules java.base,java.desktop,java.logging,java.xml,java.naming,java.management,java.security.sasl,java.sql,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.unsupported,jdk.zipfs,jdk.management \
        --strip-debug --no-man-pages --no-header-files --compress=2 \
        --output /jre-minimal

# ── Stage 3: Imagen final ─────────────────────────────────────────────────────
FROM alpine:3.19

RUN apk upgrade --no-cache && \
    addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=jre-builder /jre-minimal /opt/java
ENV JAVA_HOME=/opt/java PATH="/opt/java/bin:$PATH"

WORKDIR /app
COPY --from=builder /build/target/*.jar app.jar

# Memoria: el contenedor corre con 250 MiB y antes rozaba el límite (241 MiB).
#   - El montón baja al 50% del límite y arranca en el 25%: se reserva lo justo
#     y crece solo si hace falta, en vez de comprometer 125 MiB de entrada.
#   - SerialGC en lugar de G1: con un núcleo y poca memoria, G1 gasta de más en
#     sus propias estructuras y en hilos de recolección.
#   - C1 únicamente (TieredStopAtLevel=1): menos caché de código y mucho menos
#     trabajo de compilación, que es de donde venía buena parte de la CPU. A
#     cambio se pierde algo de pico de rendimiento, irrelevante con este tráfico.
#   - Netty reserva por defecto trozos de 16 MiB para sus búferes: con maxOrder=6
#     pasan a 512 KiB, y la memoria directa queda acotada.
#   - (fix) Aun así, la suma de techos (montón 125 + metaspace 96 + código 48 +
#     directa 64 + hilos) pasaba de 250 MiB: con picos de uso el kernel mataba el
#     contenedor y el gateway respondía 503 a /notifications/mine. Ahora los techos
#     son fijos y suman ~230 MiB: montón 96 MiB (en reposo usa ~50), metaspace 80
#     (usa ~59), código 24 (usa ~14) y directa 32. Min/MaxHeapFreeRatio devuelven
#     al sistema el montón que sobra tras cada recolección.
ENV JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -Xms48m -Xmx96m -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30 -XX:+UseSerialGC -XX:MaxMetaspaceSize=80m -XX:CompressedClassSpaceSize=24m -XX:ReservedCodeCacheSize=24m -XX:TieredStopAtLevel=1 -XX:CICompilerCount=1 -Xss512k -XX:MaxDirectMemorySize=32m -Dio.netty.allocator.maxOrder=6 -Dreactor.netty.ioWorkerCount=2 -XX:+ExitOnOutOfMemoryError -Djava.awt.headless=true -Djava.security.egd=file:/dev/./urandom"

# La imagen es la de producción: el perfil prod exige la configuración del
# despliegue (ver application-prod.yml). En local se corre con mvn y el perfil dev.
ENV SPRING_PROFILES_ACTIVE=prod

USER appuser
EXPOSE 8084

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD wget -qO- http://localhost:8084/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
