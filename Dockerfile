FROM node:22-alpine AS ui
WORKDIR /ui
COPY web/ .
RUN npm ci && npm run build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
COPY --from=ui /ui/dist/desk/browser src/main/resources/static
RUN mvn -B package
FROM eclipse-temurin:21-jre
COPY --from=build /app/target/desk-1.0.jar /app.jar
ENV DEMO_ENABLED=true
USER 10001
CMD ["java","-Xmx256m","-jar","/app.jar"]
