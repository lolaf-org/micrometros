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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class MicrometrosConsumerApplicationTest {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @TempDir
    Path rootDirectory;

    private ConfigurableApplicationContext application;

    private List<MicrometrosMeterRegistry> producers;

    @BeforeEach
    void setUp() {
        producers = List.of(producer("orders"), producer("billing"));
    }

    @AfterEach
    void tearDown() {
        producers.forEach(MeterRegistry::close);
        if (application != null) {
            application.close();
        }
    }

    @Test
    void the_applications_of_the_root_directory_are_each_exported() {
        producers.get(0).counter("requests").increment(2);
        producers.get(1).counter("requests").increment(5);

        application = start();

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(exported("orders").get("requests").counter().count()).isEqualTo(2);
            assertThat(exported("billing").get("requests").counter().count()).isEqualTo(5);
        });
    }

    @Test
    void what_is_exported_is_closed_with_the_application() {
        application = start();
        await().atMost(WAIT).until(() -> exported("orders") != null);
        MeterRegistry orders = exported("orders");

        application.close();

        assertThat(orders.isClosed()).isTrue();
    }

    @Test
    void the_consumer_is_exported_as_one_more_application() {
        application = start();

        await().atMost(WAIT).untilAsserted(() -> {
            MeterRegistry consumer = exported("micrometros-consumer");
            assertThat(consumer.get("micrometros.consumer.sessions").gauge().value()).isEqualTo(2);
            assertThat(consumer.get("micrometros.consumer.samples.lost").tag("application", "orders")
                    .functionCounter().count()).isZero();
            assertThat(consumer.find("jvm.memory.used").gauges()).isNotEmpty();
            assertThat(exported("orders").find("jvm.memory.used").gauges()).isEmpty();
        });
    }

    @Test
    void the_consumer_s_metrics_are_closed_after_it() {
        application = start();
        MeterRegistry consumer = exported("micrometros-consumer");

        application.close();

        assertThat(consumer.isClosed()).isTrue();
    }

    @Test
    void the_health_shows_the_consumer() throws Exception {
        application = start();
        await().atMost(WAIT).until(() -> exported("orders") != null && exported("billing") != null);

        HttpResponse<String> health = get("/actuator/health");
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"consumer\":{").contains("\"applications\":2")
                .contains(rootDirectory.toString()).doesNotContain("diskSpace");
        assertThat(get("/actuator/health/liveness").statusCode()).isEqualTo(200);
    }

    @Test
    void the_health_is_down_once_the_consumer_stopped() throws Exception {
        application = start();

        application.getBean(MicrometrosConsumer.class).close();

        assertThat(get("/actuator/health").statusCode()).isEqualTo(503);
        assertThat(get("/actuator/health/liveness").statusCode()).isEqualTo(503);
        assertThat(get("/actuator/health/readiness").statusCode()).isEqualTo(200);
    }

    @Test
    void a_setting_out_of_range_stops_the_application_from_starting() {
        assertThatThrownBy(() -> start("--micrometros.consumer.recorders=0"))
                .hasStackTraceContaining("At least one recorder is needed, not 0");
        assertThatThrownBy(() -> start("--micrometros.consumer.idle-strategy.fixed.park=0ms"))
                .hasStackTraceContaining("The park must be positive, not PT0S");
    }

    private ConfigurableApplicationContext start(String... arguments) {
        SpringApplication springApplication = new SpringApplicationBuilder(
                MicrometrosConsumerApplication.class, InMemoryExporter.class)
                .properties("server.port=0", "micrometros.consumer.root-directory=" + rootDirectory)
                .build();
        return springApplication.run(arguments);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        String port = application.getEnvironment().getProperty("local.server.port");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private MicrometrosMeterRegistry producer(String applicationName) {
        return new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName(applicationName)
                .rootDirectory(rootDirectory)
                .build());
    }

    private MeterRegistry exported(String applicationName) {
        return application.getBean(InMemoryExporter.class).registries.get(applicationName);
    }

    @Configuration
    static class InMemoryExporter {

        private final Map<String, MeterRegistry> registries = new ConcurrentHashMap<>();

        @Bean
        RegistryFactory inMemory() {
            return (identity, sampleClock) -> {
                MeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock);
                registries.put(identity.applicationName(), registry);
                return registry;
            };
        }
    }
}
