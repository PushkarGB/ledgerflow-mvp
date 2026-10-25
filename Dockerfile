# Multi-stage Dockerfile for LedgerFlow Spring Boot Backend
FROM eclipse-temurin:17-jdk-alpine AS builder

WORKDIR /app

# Copy maven wrapper and pom.xml first for layer caching
COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw

# Download dependencies offline
RUN ./mvnw dependency:go-offline -B

# Copy source code and build production artifact
COPY src ./src
RUN ./mvnw clean package -DskipTests

# Stage 2: Minimal hardened runtime image
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

# Create non-root system user for security
RUN addgroup -S ledgergroup && adduser -S ledgeruser -G ledgergroup

# Copy compiled jar from builder stage
COPY --from=builder /app/target/ledgerflow-0.0.1-SNAPSHOT.jar app.jar

# Set ownership to non-root user
USER ledgeruser

EXPOSE 8080

ENTRYPOINT ["java", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
