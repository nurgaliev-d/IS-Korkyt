FROM eclipse-temurin:17-jre

WORKDIR /app
RUN mkdir -p /app/data && chown 10001:10001 /app/data
COPY build/secure-notes-web-1.0.0.jar /app/app.jar

ENV SERVER_ADDRESS=0.0.0.0 SERVER_PORT=8080
EXPOSE 8080
USER 10001:10001

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
