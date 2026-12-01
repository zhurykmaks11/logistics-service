# ЛР7: образ shipment-service. Спершу зібрати jar: ./mvnw -pl shipment-service -am package
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/shipment-service-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
