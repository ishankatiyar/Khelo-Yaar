FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml ./
COPY src ./src
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S battle && adduser -S battle -G battle
WORKDIR /app
COPY --from=build --chown=battle:battle /app/target/bhajan-battle-1.0.0.jar app.jar
USER battle
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
