FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 --mount=type=secret,id=maven-settings,target=/run/secrets/maven-settings \
    if [ -s /run/secrets/maven-settings ]; then \
      ./mvnw --settings /run/secrets/maven-settings --batch-mode package -Dmaven.test.skip=true; \
    else \
      printf '<settings/>' > /tmp/build-maven-settings.xml; \
      ./mvnw --settings /tmp/build-maven-settings.xml --batch-mode package -Dmaven.test.skip=true; \
    fi

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=builder --chown=10001:10001 /app/target/ProjectTaskManager-0.0.1-SNAPSHOT.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
