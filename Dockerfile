FROM maven:3.9.12-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src src
RUN mvn -B verify
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN groupadd --system signmate && useradd --system --gid signmate signmate
COPY --from=build /app/target/signmate-backend-1.0.0.jar app.jar
USER signmate
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

