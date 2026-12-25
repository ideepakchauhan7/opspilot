FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /src

COPY pom.xml .

RUN mvn -B dependency:go-offline

COPY src ./src

RUN mvn -B -DskipTests package


FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build --chown=10001:10001 \
    /src/target/*.jar /app/app.jar

USER 10001:10001

EXPOSE 8082

ENTRYPOINT ["java", "-jar", "/app/app.jar"]