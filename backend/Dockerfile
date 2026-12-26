# Packages the backend. It runs no tests: some need Docker or files outside this folder.
# Run "mvnw clean verify" on the same commit first (docs/TESTING_STRATEGY.md).

FROM eclipse-temurin:21.0.13.1_2-jdk-alpine-3.24 AS build
WORKDIR /build
# Exactly the files that .dockerignore lets through. This stage is not shipped, but it stays in the build cache.
COPY . .
# The cache stays on the building computer and is not part of any image.
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -ntp -Dmaven.test.skip=true package
# Libraries change less often than the application, so they get their own layers.
RUN java -Djarmode=tools -jar target/cun-backend-*.jar extract --layers --destination layers \
 && mv layers/application/cun-backend-*.jar layers/application/cun-backend.jar

FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24
# Fixes that Alpine published after the base image was built. CI scans the result.
RUN apk upgrade --no-cache
RUN addgroup -S -g 10001 cun && adduser -S -D -H -u 10001 -G cun cun
WORKDIR /app
# The files belong to root, so the application cannot change itself.
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/spring-boot-loader/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./
USER 10001:10001
EXPOSE 8080
# Ready to serve: 503 while the database is unreachable. The check itself can take 5 seconds then.
HEALTHCHECK --interval=30s --timeout=10s --retries=2 --start-period=60s --start-interval=2s \
  CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/api/actuator/health"]
# Without a shell, Java is process 1 and receives the stop signal itself.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+ExitOnOutOfMemoryError", "-jar", "cun-backend.jar"]
