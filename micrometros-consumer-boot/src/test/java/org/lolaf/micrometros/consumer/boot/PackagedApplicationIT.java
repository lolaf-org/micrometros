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

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * The application as it is installed, from its jar and those of the exporters in the plugins folder, reading what
 * this JVM records.
 */
class PackagedApplicationIT {

    private static final String VERSION = System.getProperty("micrometros.version");

    private static final Duration WAIT = Duration.ofSeconds(60);

    private static final Pattern STARTED = Pattern.compile("Tomcat started on port (\\d+)");

    private static final Pattern READY = Pattern.compile("Started MicrometrosConsumerApplication");

    @TempDir
    Path installation;

    @TempDir
    Path rootDirectory;

    private Path log;

    private List<MeterRegistry> producers;

    private List<String> collected;

    private HttpServer collector;

    private Process application;

    @BeforeEach
    void setUp() throws Exception {
        log = installation.resolve("log");
        producers = new ArrayList<>();
        collected = new CopyOnWriteArrayList<>();
        collector = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        collector.createContext("/v1/metrics", this::collect);
        collector.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        producers.forEach(MeterRegistry::close);
        if (application != null) {
            application.destroyForcibly().waitFor();
        }
        collector.stop(0);
    }

    @Test
    void with_the_prometheus_jar_an_application_is_on_the_page_until_it_ends() throws Exception {
        install("prometheus");
        start();
        MeterRegistry orders = producer("orders");

        orders.counter("placed").increment(3);
        orders.timer("latency").record(Duration.ofSeconds(2));

        await().atMost(WAIT).untilAsserted(() -> assertThat(get("/metrics").body())
                .contains("placed_total{application=\"orders\",instance=\"host1\"} 3.0\n")
                .contains("latency_seconds_count{application=\"orders\",instance=\"host1\"} 1\n")
                .contains("latency_seconds_sum{application=\"orders\",instance=\"host1\"} 2.0\n")
                .contains("micrometros_consumer_sessions{application=\"micrometros-consumer\""));
        assertThat(get("/actuator/health").body()).contains("\"applications\":1");

        orders.close();
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(get("/metrics").body()).doesNotContain("orders");
            assertThat(rootDirectory).isEmptyDirectory();
        });
    }

    @Test
    void with_the_otlp_jar_the_last_metrics_of_an_application_are_sent_when_it_ends() throws Exception {
        install("otlp");
        start("micrometros.consumer.exporter.otlp.step=1h");
        MeterRegistry orders = producer("orders");

        orders.counter("placed").increment(3);
        orders.close();

        await().atMost(WAIT).untilAsserted(() -> assertThat(collected)
                .anyMatch(metrics -> metrics.contains("orders") && metrics.contains("placed")));
    }

    @Test
    void with_both_jars_each_application_goes_to_the_exporter_it_matches() throws Exception {
        install("otlp", "prometheus");
        start("micrometros.consumer.exporter.otlp.step=1s",
                "micrometros.consumer.exporter.otlp.applications=orders",
                "micrometros.consumer.exporter.prometheus.applications=billing,micrometros-*");

        producer("orders").counter("placed").increment();
        producer("billing").counter("paid").increment();

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(get("/metrics").body()).contains("paid_total").doesNotContain("placed_total");
            assertThat(collected).anyMatch(metrics -> metrics.contains("placed"));
        });
        assertThat(collected).noneMatch(metrics -> metrics.contains("paid"));
        assertThat(log()).doesNotContain("ERROR").doesNotContain("WARN");
    }

    @Test
    void with_both_jars_and_no_setting_the_first_exporter_has_everything_and_an_error_says_so() throws Exception {
        install("otlp", "prometheus");
        start("micrometros.consumer.exporter.otlp.step=1s");

        producer("orders").counter("placed").increment();

        await().atMost(WAIT).untilAsserted(() -> assertThat(collected).anyMatch(metrics -> metrics.contains("placed")));
        assertThat(get("/metrics").body()).doesNotContain("placed_total");
        assertThat(log()).contains("Several exporters match the application orders: otlp, prometheus");
    }

    @Test
    void with_no_jar_it_starts_all_the_same_and_stops_when_asked_to() throws Exception {
        start();

        assertThat(get("/actuator/health").statusCode()).isEqualTo(200);
        assertThat(log()).contains("Micrometros has no exporter");

        application.destroy();

        assertThat(application.waitFor(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(application.exitValue()).isEqualTo(143);
    }

    private void install(String... exporters) throws Exception {
        Path plugins = Files.createDirectory(installation.resolve("plugins"));
        for (String exporter : exporters) {
            String module = "micrometros-consumer-exporter-" + exporter;
            Files.copy(jar(Path.of("..", module), module), plugins.resolve(module + ".jar"));
        }
    }

    private void start(String... settings) throws Exception {
        List<String> properties = new ArrayList<>(List.of(settings));
        properties.add("server.port=0");
        properties.add("micrometros.consumer.root-directory=" + rootDirectory);
        properties.add("micrometros.consumer.exporter.otlp.url=http://localhost:"
                + collector.getAddress().getPort() + "/v1/metrics");
        Files.write(installation.resolve("application.properties"), properties);
        application = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", jar(Path.of(""), "micrometros-consumer-boot").toAbsolutePath().toString())
                .directory(installation.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        await().atMost(WAIT).until(() -> READY.matcher(log()).find());
    }

    private static Path jar(Path moduleDirectory, String module) {
        return moduleDirectory.resolve("target").resolve(module + "-" + VERSION + ".jar");
    }

    private MeterRegistry producer(String applicationName) {
        MeterRegistry producer = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName(applicationName)
                .instanceName("host1")
                .rootDirectory(rootDirectory)
                .build());
        producers.add(producer);
        return producer;
    }

    private String log() throws Exception {
        return Files.readString(log);
    }

    private HttpResponse<String> get(String path) throws Exception {
        Matcher started = STARTED.matcher(log());
        assertThat(started.find()).isTrue();
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + started.group(1) + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void collect(HttpExchange exchange) throws IOException {
        collected.add(new String(exchange.getRequestBody().readAllBytes(), ISO_8859_1));
        exchange.sendResponseHeaders(200, -1);
        exchange.close();
    }
}
