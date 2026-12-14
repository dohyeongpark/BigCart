# 1단계: jar 빌드. 테스트는 Testcontainers 가 Docker 를 요구하므로 이미지 빌드에서는 건너뛴다.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
# 의존성을 먼저 받아 두면 소스만 바뀌었을 때 이 층을 재사용한다.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package && cp target/*.jar app.jar

# 2단계: 실행 이미지
FROM eclipse-temurin:21-jre
WORKDIR /app
ENV TZ=Asia/Seoul
COPY --from=build /build/app.jar app.jar
EXPOSE 8080
# 컨테이너 메모리 한도의 75% 를 힙으로 쓴다(한도는 compose.prod.yaml 의 mem_limit).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
