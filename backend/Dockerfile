# Stage 1: Build the Spring Boot JAR with Maven + Java 21
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

# Cache dependencies first for faster rebuilds
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B clean package -DskipTests

# Stage 2: Minimal production runtime image
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Run as non-root user for security
RUN addgroup -S worksphere && adduser -S worksphere -G worksphere
COPY --from=build /app/target/*.jar app.jar
RUN chown worksphere:worksphere app.jar
USER worksphere

ENV PORT=8080
EXPOSE 8080

# Render injects PORT; prod profile strictly enforces Supabase PostgreSQL + JWT_SECRET
ENTRYPOINT ["sh", "-c", "java -Dspring.profiles.active=prod -Dserver.port=${PORT:-8080} -Dserver.address=0.0.0.0 -jar /app/app.jar"]
