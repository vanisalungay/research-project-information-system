# API image. Build the jar on the host first:
#   mvn clean package -DskipTests
# then: docker build -f Dockerfile -t rpis-api:1 .
FROM eclipse-temurin:17-jre

WORKDIR /app
COPY target/backend-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
