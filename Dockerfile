# Etapa 1: build
FROM maven:3.10.0-eclipse-temurin-17-alpine AS build
WORKDIR /app
COPY pom.xml ./
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

# Etapa 2: runtime
FROM eclipse-temurin:17.0.21.1_2-jre-alpine
WORKDIR /app
RUN addgroup -S campusbite && adduser -S campusbite -G campusbite
COPY --from=build /app/target/*.jar app.jar
USER campusbite
ENV MAIN_CLASS=edu.campusbite.CampusBiteSisaDGordilloCTigreJApplication
ENTRYPOINT ["sh", "-c", "exec java -Djava.rmi.server.hostname=$(hostname -i) -Dloader.main=$MAIN_CLASS -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher"]
