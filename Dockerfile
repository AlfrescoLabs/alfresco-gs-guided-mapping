FROM node:22 AS ui-build
COPY schema/ /src/schema/
COPY ui/ /src/ui/
WORKDIR /src/ui
RUN npm ci && npm run build

FROM maven:3-eclipse-temurin-21 AS service-build
COPY schema/ /src/schema/
COPY service/ /src/service/
COPY --from=ui-build /src/ui/dist/ui/browser/ /src/service/app/src/main/resources/static/
WORKDIR /src/service
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre AS runtime
RUN useradd --uid 10001 --no-create-home --shell /usr/sbin/nologin app
COPY --from=service-build /src/service/app/target/app.jar /app.jar
COPY config/ /config/
COPY docker-entrypoint.sh /docker-entrypoint.sh
RUN chmod +x /docker-entrypoint.sh
USER app
EXPOSE 8080
ENTRYPOINT ["/docker-entrypoint.sh"]
