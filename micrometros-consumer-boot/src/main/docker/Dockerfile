#
# Copyright © 2026 Lolaf.org
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# The consumer application as a container image. From the root of the repository:
#
#   ./mvnw package -DskipTests
#   docker build -f micrometros-consumer-boot/src/main/docker/Dockerfile -t micrometros-consumer:dev .

ARG JRE_IMAGE=eclipse-temurin:17-jre-alpine

FROM ${JRE_IMAGE} AS extract
WORKDIR /build
COPY micrometros-consumer-boot/target/micrometros-consumer-boot-*.jar application.jar
# With its launcher, which is what reads the plugins folder
RUN java -Djarmode=tools -jar application.jar extract --layers --launcher --destination extracted

FROM ${JRE_IMAGE}

LABEL org.opencontainers.image.title="Micrometros consumer" \
      org.opencontainers.image.description="Exports the metrics that applications record through Micrometros." \
      org.opencontainers.image.url="https://github.com/lolaf-org/micrometros" \
      org.opencontainers.image.source="https://github.com/lolaf-org/micrometros" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN addgroup -S -g 1000 micrometros && adduser -S -u 1000 -G micrometros -H -D micrometros

WORKDIR /opt/micrometros
# What changes the least first
COPY --from=extract /build/extracted/dependencies/ ./
COPY --from=extract /build/extracted/spring-boot-loader/ ./
COPY --from=extract /build/extracted/snapshot-dependencies/ ./
COPY --from=extract /build/extracted/application/ ./
# Off until LOADER_PATH names them, as they are not in plugins
COPY micrometros-consumer-exporter-otlp/target/micrometros-consumer-exporter-otlp-*.jar exporters/otlp/
COPY micrometros-consumer-exporter-prometheus/target/micrometros-consumer-exporter-prometheus-*.jar exporters/prometheus/

# To be replaced by the user of the applications, as the consumer must read and delete their files
USER micrometros:micrometros

EXPOSE 8080

ENV JDK_JAVA_OPTIONS="-XX:MaxRAMPercentage=65.0 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.PropertiesLauncher"]
