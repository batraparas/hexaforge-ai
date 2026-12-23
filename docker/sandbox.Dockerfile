FROM eclipse-temurin:21-jre-alpine

RUN addgroup -S hexaforge && adduser -S -G hexaforge hexaforge

WORKDIR /app
COPY hexaforge-cli/target/hexaforge-cli-*.jar /app/hexaforge-cli.jar
RUN chown -R hexaforge:hexaforge /app

USER hexaforge

ENTRYPOINT ["java", "-jar", "/app/hexaforge-cli.jar"]
CMD ["--help"]
