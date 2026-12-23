# ========== 阶段1：构建（带 Maven+JDK，只在本地/CI 跑，不在 2G 服务器上跑） ==========
FROM maven:3.9-amazoncorretto-21 AS builder
WORKDIR /build

# 阿里云 Maven 源，解决中央仓库 SSL 握手/速度问题
RUN echo '<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0" \
xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \
xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.2.0 https://maven.apache.org/xsd/settings-1.2.0.xsd"> \
<mirrors><mirror><id>aliyunmaven</id><mirrorOf>central</mirrorOf> \
<name>aliyun</name><url>https://maven.aliyun.com/repository/public</url></mirror></mirrors> \
</settings>' > /usr/share/maven/conf/settings.xml

# 先只拷 pom 预热依赖缓存：源码改动时不必重复下载所有依赖（Docker 层缓存）
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

# 再拷源码打包
COPY src ./src
RUN mvn -q -B clean package -DskipTests

# ========== 阶段2：运行（精简 JRE，最终镜像只含 jar + 运行环境） ==========
FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

# 用非 root 用户运行，更安全（容器被破时权限受限）
RUN useradd -r -u 10001 appuser
COPY --from=builder /build/target/li-fitness-agent-0.0.1-SNAPSHOT.jar app.jar
USER appuser

EXPOSE 8123
# 2G 小机器：限堆 512M + SerialGC（最省内存的垃圾回收器）
ENV JAVA_OPTS="-Xmx512m -XX:+UseSerialGC"
# prod 的自动配置排除项交给 application-prod.yml 管理，这里只指定 profile
ENTRYPOINT ["sh","-c","java $JAVA_OPTS -jar /app/app.jar --spring.profiles.active=prod"]
