FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
RUN ./gradlew -q --no-daemon bootJar

FROM eclipse-temurin:21-jre
COPY --from=build /src/build/libs/knowledge-graph-sync.jar /app.jar
USER 10001
# 컨테이너 밖에는 compose가 정한 주소로만 열린다
ENV SERVER_ADDRESS=0.0.0.0
ENTRYPOINT ["java", "-Xmx512m", "-jar", "/app.jar"]
