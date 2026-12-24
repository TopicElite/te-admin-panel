# syntax=docker/dockerfile:1.7
#
# TE Admin Panel — container image.
#
# Stage 1 builds the boot jar with the Gradle wrapper, stage 2 runs it on a plain JRE with the
# tools the panel calls through ProcessBuilder (ssh, rsync, cp).
#
#   docker build -t te-admin-panel .
#
# The Java version must match `java.toolchain` in build.gradle.kts.

ARG JAVA_VERSION=25

# ---------------------------------------------------------------------------------------------
# Build
# ---------------------------------------------------------------------------------------------
FROM eclipse-temurin:${JAVA_VERSION}-jdk AS build
WORKDIR /workspace

# Wrapper and build scripts first, so the dependency layer is cached until they change.
# sharing=locked: parallel builds wait for each other, Gradle allows one build per cache folder.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

COPY src ./src
# Script modules (script-modules/<module>/): sources, templates, Liquibase and handbook pages of every module in the
# checkout. build.gradle.kts adds each folder found; without this line the image had no script module at all.
COPY script-modules ./script-modules
# The user guide (Markdown of the documentation website) goes into the JAR: build.gradle.kts → processResources.
COPY docs/handbook ./docs/handbook
# Version shown in the panel; the release workflow passes the tag (empty = 0.1.0-SNAPSHOT).
ARG PANEL_VERSION=
# Tests run in CI; the image build only compiles and packages.
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon bootJar -x test ${PANEL_VERSION:+-Pversion=$PANEL_VERSION} \
    && cp build/libs/te-admin-panel.jar /workspace/app.jar

# ---------------------------------------------------------------------------------------------
# Runtime
# ---------------------------------------------------------------------------------------------
FROM eclipse-temurin:${JAVA_VERSION}-jre

# Default UID/GID of the panel user. Can be changed at build time (build args) or at start
# (PUID/PGID environment variables, applied by the entrypoint).
ARG PUID=1000
ARG PGID=1000

# openssh-client + rsync: deploy transfer, Lua file writes and remote cfg files over SSH.
# cp comes with coreutils; wget serves the health check (the Java 25 JRE image no longer ships it,
# without it every container stayed "unhealthy").
RUN apt-get update \
    && apt-get install -y --no-install-recommends openssh-client rsync wget \
    && rm -rf /var/lib/apt/lists/* \
    # The Ubuntu base image ships a user "ubuntu" with UID/GID 1000 — remove it so that the
    # panel user can take that ID.
    && (userdel --remove ubuntu 2>/dev/null || true) \
    && (groupdel ubuntu 2>/dev/null || true) \
    && groupadd --gid "${PGID}" panel \
    && useradd --uid "${PUID}" --gid panel --home-dir /home/panel --create-home --shell /usr/sbin/nologin panel \
    && mkdir -p /app /data /ssh \
    && chown panel:panel /data

# Confirmed SSH host keys are written to /data/ssh, one file per server (docs/servers.md).
COPY --chmod=0755 docker/entrypoint.sh /usr/local/bin/entrypoint.sh
COPY --from=build /workspace/app.jar /app/te-admin-panel.jar

ENV HOME=/home/panel \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -Djava.security.egd=file:/dev/./urandom" \
    # Log to stdout only (an empty name switches Spring Boot's file log off).
    LOGGING_FILE_NAME="" \
    # Everything the panel writes goes below /data (setup code, recovery request: PANEL_DATA_DIR).
    PANEL_DATA_DIR=/data \
    # The update card offers the compose commands instead of the JAR steps (panel.install).
    PANEL_INSTALL=docker

VOLUME ["/data"]
EXPOSE 8080
WORKDIR /app

# The login page is public and renders without a session — a 200 there means the web layer is up.
# Will move to the Actuator health endpoint once that exists.
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/login || exit 1

ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
