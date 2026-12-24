# Build trên máy đang chạy lệnh (BUILDPLATFORM), vì file jar giống nhau trên x86 và ARM.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && sh mvnw -B -ntp -q dependency:go-offline
COPY src src
RUN sh mvnw -B -ntp -q package -DskipTests \
	&& java -Djarmode=tools -jar target/backend-*.jar extract --layers --destination /out --application-filename app.jar

# Tầng cuối chỉ COPY, không RUN, nên build được cho ARM mà không cần giả lập.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /out/dependencies/ ./
COPY --from=build /out/spring-boot-loader/ ./
COPY --from=build /out/snapshot-dependencies/ ./
COPY --from=build /out/application/ ./
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
