# Build context: repo root (set in docker-compose.yml)
# Stage 1: Build
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
COPY shared-lib/pom.xml            shared-lib/pom.xml
COPY notification-service/pom.xml  notification-service/pom.xml
COPY api-gateway/pom.xml           api-gateway/pom.xml
COPY order-service/pom.xml         order-service/pom.xml
COPY inventory-service/pom.xml     inventory-service/pom.xml

RUN --mount=type=cache,target=/root/.m2 \
    mvn -ntp dependency:go-offline -pl notification-service -am -q

COPY shared-lib/src           shared-lib/src
COPY notification-service/src notification-service/src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -ntp package -DskipTests -pl notification-service -am

# Stage 2: Runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=builder /build/notification-service/target/*.jar app.jar
RUN chown appuser:appgroup app.jar

USER appuser
EXPOSE 8080

ENTRYPOINT ["java", \
  "-XX:+UseZGC", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Dspring.threads.virtual.enabled=true", \
  "-jar", "app.jar"]
