FROM gradle:8.5-jdk17 AS build
WORKDIR /app
COPY . .
RUN gradle shadowJar --no-daemon

FROM openjdk:17-slim
WORKDIR /app

# Install required packages
RUN apt-get update && apt-get install -y \
    curl \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build /app/build/libs/*-all.jar app.jar

EXPOSE 8080

ENV SERVER_HOST=0.0.0.0
ENV SERVER_PORT=8080
ENV STORAGE_PROVIDER=LOCAL
ENV LOCAL_STORAGE_PATH=/app/backups

RUN mkdir -p /app/backups /app/logs

CMD ["java", "-jar", "app.jar"]
