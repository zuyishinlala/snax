FROM node:24-alpine AS page
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web ./
RUN npm run build

FROM eclipse-temurin:25-jdk AS app
WORKDIR /snax
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY src/main src/main
COPY --from=page /web/dist src/main/resources/static
RUN ./mvnw -B -ntp -q -Dmaven.test.skip=true package && mv target/snax-*.jar snax.jar

FROM eclipse-temurin:25-jre
RUN useradd --system snax
USER snax
COPY --from=app /snax/snax.jar /snax.jar
ENTRYPOINT ["java", "-jar", "/snax.jar"]
