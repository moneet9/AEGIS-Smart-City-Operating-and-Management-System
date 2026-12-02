FROM gradle:8.14-jdk21-alpine AS build
WORKDIR /workspace
COPY . .
RUN gradle clean build --no-daemon

FROM eclipse-temurin:21-jre-alpine AS city-api
WORKDIR /app
COPY --from=build /workspace/build/libs/city-api.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

FROM eclipse-temurin:21-jre-alpine AS sensor-simulator
WORKDIR /app
COPY --from=build /workspace/sensor-simulator/build/libs/sensor-simulator.jar /app/app.jar
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
