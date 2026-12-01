# ЛР7: образ pricing-service. Спершу зібрати jar: ./mvnw -pl pricing-service -am package
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/pricing-service-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
