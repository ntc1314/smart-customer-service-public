FROM eclipse-temurin:17-jdk-jammy

LABEL maintainer="smart-customer-service"
LABEL description="API gateway service"

WORKDIR /app

COPY service-gateway/target/service-gateway-1.0.0.jar app.jar

# 生成 AppCDS 共享归档：与当前 jar 严格匹配；构建时禁用 Nacos/DB/Web 避免联网与常驻线程，
# 上下文刷新后即退出落盘；归档不匹配时 JVM 自动降级，不影响启动；timeout 兜底防卡构建
RUN timeout 90 java -XX:ArchiveClassesAtExit=app-cds.jsa \
    -Dspring.main.web-application-type=none \
    -Dspring.cloud.nacos.discovery.enabled=false \
    -Dspring.cloud.nacos.config.enabled=false \
    -Dspring.datasource.enabled=false \
    -Dspring.data.redis.enabled=false \
    -jar app.jar || true

ENV JAVA_OPTS="-Xms256m -Xmx512m"

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
