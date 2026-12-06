FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir /datos
COPY --from=build /app/target/pista-municipal-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8191
ENTRYPOINT ["java", "-jar", "app.jar"]
