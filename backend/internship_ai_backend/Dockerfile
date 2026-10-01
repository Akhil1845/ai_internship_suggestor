# Multi-stage Docker build for CareerPilot Spring Boot Backend
FROM maven:3.9.6-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn clean package -DskipTests

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8089
ENV PORT=8089
ENV APP_DB=postgres
ENTRYPOINT ["java", "-Dserver.port=${PORT:-8089}", "-jar", "app.jar"]
