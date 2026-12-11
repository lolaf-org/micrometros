/*
 * Copyright © 2026 Lolaf.org
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lolaf.micrometros.consumer.boot;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * The container image, reading what this JVM records in a directory they share. Only with the name of an image in
 * {@code -Ddocker.image}, so that the ordinary build needs no Docker.
 */
@EnabledIfSystemProperty(named = "docker.image", matches = ".+")
class ConsumerImageIT {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @TempDir
    Path rootDirectory;

    private String container;

    @AfterEach
    void tearDown() throws Exception {
        if (container != null) {
            docker("rm", "--force", container);
        }
    }

    @Test
    void an_application_outside_the_container_is_exported_until_it_ends() throws Exception {
        start("--env", "LOADER_PATH=exporters/prometheus");
        MicrometrosMeterRegistry producer = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .instanceName("host1")
                .rootDirectory(rootDirectory)
                .build());

        producer.counter("orders.placed").increment(3);
        await().atMost(WAIT).ignoreExceptions().untilAsserted(() -> assertThat(get("/metrics").body())
                .contains("orders_placed_total{application=\"orders\",instance=\"host1\"} 3.0\n"));

        producer.close();
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(get("/metrics").body()).doesNotContain("orders_placed_total");
            assertThat(rootDirectory).isEmptyDirectory();
        });
    }

    @Test
    void several_exporters_are_turned_on_together() throws Exception {
        start("--env", "LOADER_PATH=exporters/otlp,exporters/prometheus",
                "--env", "MICROMETROS_CONSUMER_EXPORTER_OTLP_APPLICATIONS=orders");
        awaitHealthy();

        assertThat(docker("logs", container))
                .contains("exports with otlp the applications orders")
                .contains("exports with prometheus the applications *");
    }

    @Test
    void no_exporter_is_on_until_named() throws Exception {
        start();
        awaitHealthy();

        assertThat(get("/metrics").statusCode()).isEqualTo(404);
        assertThat(docker("logs", container)).contains("Micrometros has no exporter");
    }

    @Test
    void it_stops_when_asked_to() throws Exception {
        start();
        awaitHealthy();

        docker("stop", "--time", "20", container);

        assertThat(docker("inspect", "--format", "{{.State.ExitCode}}", container)).isEqualTo("143");
    }

    /**
     * As the user who runs the test, whose files it must read and delete, with nothing else it can write to.
     */
    private void start(String... arguments) throws Exception {
        String user = Files.getAttribute(rootDirectory, "unix:uid") + ":"
                + Files.getAttribute(rootDirectory, "unix:gid");
        List<String> run = List.of("run", "--detach", "--user", user, "--read-only", "--tmpfs", "/tmp",
                "--publish", "127.0.0.1::8080", "--volume", rootDirectory + ":/dev/shm/micrometros");
        container = docker(Stream.of(run.stream(), Stream.of(arguments), Stream.of(System.getProperty("docker.image")))
                .flatMap(part -> part)
                .toArray(String[]::new));
    }

    private void awaitHealthy() {
        await().atMost(WAIT).ignoreExceptions().until(() -> get("/actuator/health").statusCode() == 200);
    }

    private HttpResponse<String> get(String path) throws Exception {
        String address = docker("port", container, "8080");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + address + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String docker(String... arguments) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
                Stream.concat(Stream.of("docker"), Stream.of(arguments)).toList()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), UTF_8).strip();
        assertThat(process.waitFor()).as(output).isZero();
        return output;
    }
}
