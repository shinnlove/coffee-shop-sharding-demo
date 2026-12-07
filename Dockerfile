FROM maven:3.9.9-eclipse-temurin-8 AS build
WORKDIR /src
COPY pom.xml ./
COPY src ./src
RUN mvn -B -ntp package

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /src/target/coffee-shop-sharding.jar /app/coffee-shop-sharding.jar
EXPOSE 8088
ENTRYPOINT ["java", "-Xms96m", "-Xmx512m", "-XX:ActiveProcessorCount=4", "-jar", "/app/coffee-shop-sharding.jar"]
