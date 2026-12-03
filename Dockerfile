# The UI and service build stages give platform-independent output (static files and a jar),
# so they run on the build machine's platform. Only the runtime stage is built per target platform.
FROM --platform=$BUILDPLATFORM node:22 AS ui-build
COPY schema/ /src/schema/
COPY ui/ /src/ui/
WORKDIR /src/ui
RUN npm ci && npm run build

FROM --platform=$BUILDPLATFORM maven:3-eclipse-temurin-21 AS service-build
COPY schema/ /src/schema/
COPY service/ /src/service/
COPY --from=ui-build /src/ui/dist/ui/browser/ /src/service/app/src/main/resources/static/
WORKDIR /src/service
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre AS runtime
LABEL org.opencontainers.image.licenses="Apache-2.0"
RUN useradd --uid 10001 --no-create-home --shell /usr/sbin/nologin app
COPY --from=service-build /src/service/app/target/app.jar /app.jar
# Default target content types and naming table. A mount on /config replaces them.
COPY config/ /config/
# Extra CA certificates (PEM files) are read from /certs when it is mounted.
COPY --chmod=755 docker-entrypoint.sh /docker-entrypoint.sh
USER app
EXPOSE 8080
ENTRYPOINT ["/docker-entrypoint.sh"]
