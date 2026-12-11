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
package org.lolaf.micrometros.consumer.exporter.otlp;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.registry.otlp.AggregationTemporality;
import io.micrometer.registry.otlp.CompressionMode;
import io.micrometer.registry.otlp.HistogramFlavor;
import io.micrometer.registry.otlp.OtlpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class OtlpExporterTest {

    private static final String PREFIX = "micrometros.consumer.exporter.otlp.";

    private static final ProducerIdentity ORDERS = ProducerIdentity.builder()
            .applicationName("orders")
            .instanceName("host1")
            .attribute("service.version", "4.2")
            .attribute("deployment.environment", "dev")
            .build();

    private HttpServer collector;

    private BlockingQueue<Request> requests;

    @BeforeEach
    void setUp() throws IOException {
        requests = new LinkedBlockingQueue<>();
        collector = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        collector.createContext("/v1/metrics", this::receive);
        collector.start();
    }

    @AfterEach
    void tearDown() {
        collector.stop(0);
    }

    @Test
    void a_producer_s_meters_are_sent_under_its_name() throws Exception {
        export(ORDERS, "url=" + url());

        Request request = received();
        assertThat(request.body).contains("orders.placed")
                .contains("service.name").contains("orders")
                .contains("service.instance.id").contains("host1")
                .contains("service.version").contains("4.2");
    }

    @Test
    void the_headers_and_the_compression_are_those_set() throws Exception {
        export(ORDERS, "url=" + url(), "headers.Api-Key=secret", "compression-mode=gzip");

        Request request = received();
        assertThat(request.headers.getFirst("Api-Key")).isEqualTo("secret");
        assertThat(request.headers.getFirst("Content-Encoding")).isEqualTo("gzip");
        assertThat(request.body).contains("orders.placed");
    }

    @Test
    void the_attributes_set_replace_the_producer_s() {
        withProperties(properties -> assertThat(new ProducerOtlpConfig(properties, ORDERS).resourceAttributes())
                        .containsOnly(
                                entry("service.name", "orders"),
                                entry("service.instance.id", "host1"),
                                entry("service.version", "4.2"),
                                entry("deployment.environment", "prod"),
                                entry("host.name", "server7")),
                "resource-attributes.deployment.environment=prod",
                "resource-attributes.host.name=server7");
    }

    @Test
    void what_is_not_set_has_micrometer_s_default() {
        withProperties(properties -> {
            OtlpConfig config = new ProducerOtlpConfig(properties, ORDERS);
            OtlpConfig micrometer = OtlpConfig.DEFAULT;
            assertThat(config.url()).isEqualTo(micrometer.url());
            assertThat(config.step()).isEqualTo(micrometer.step());
            assertThat(config.headers()).isEqualTo(micrometer.headers());
            assertThat(config.compressionMode()).isEqualTo(micrometer.compressionMode());
            assertThat(config.batchSize()).isEqualTo(micrometer.batchSize());
            assertThat(config.baseTimeUnit()).isEqualTo(micrometer.baseTimeUnit());
            assertThat(config.histogramFlavor()).isEqualTo(micrometer.histogramFlavor());
            assertThat(config.histogramFlavorPerMeter()).isEqualTo(micrometer.histogramFlavorPerMeter());
            assertThat(config.publishMaxGaugeForHistograms()).isEqualTo(micrometer.publishMaxGaugeForHistograms());
            assertThat(config.maxScale()).isEqualTo(micrometer.maxScale());
            assertThat(config.maxBucketCount()).isEqualTo(micrometer.maxBucketCount());
            assertThat(config.maxBucketsPerMeter()).isEqualTo(micrometer.maxBucketsPerMeter());
        });
    }

    @Test
    void every_property_reaches_micrometer() {
        withProperties(properties -> {
            OtlpConfig config = new ProducerOtlpConfig(properties, ORDERS);
            assertThat(config.step()).isEqualTo(Duration.ofSeconds(10));
            assertThat(config.batchSize()).isEqualTo(100);
            assertThat(config.baseTimeUnit()).isEqualTo(TimeUnit.SECONDS);
            assertThat(config.compressionMode()).isEqualTo(CompressionMode.GZIP);
            assertThat(config.histogramFlavor()).isEqualTo(HistogramFlavor.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM);
            assertThat(config.histogramFlavorPerMeter())
                    .isEqualTo(Map.of("http.server", HistogramFlavor.EXPLICIT_BUCKET_HISTOGRAM));
            assertThat(config.publishMaxGaugeForHistograms()).isFalse();
            assertThat(config.maxScale()).isEqualTo(10);
            assertThat(config.maxBucketCount()).isEqualTo(40);
            assertThat(config.maxBucketsPerMeter()).isEqualTo(Map.of("http.server", 20));
            assertThat(config.aggregationTemporality()).isEqualTo(AggregationTemporality.CUMULATIVE);
            assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
            assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(3));
        },
                "step=10s", "batch-size=100", "base-time-unit=seconds", "compression-mode=gzip",
                "histogram-flavor=base2-exponential-bucket-histogram",
                "histogram-flavor-per-meter.http.server=explicit-bucket-histogram",
                "publish-max-gauge-for-histograms=false", "max-scale=10", "max-bucket-count=40",
                "max-buckets-per-meter.http.server=20", "connect-timeout=2s", "read-timeout=3s");
    }

    @Test
    void the_application_finds_it_under_its_name() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(OtlpExporterAutoConfiguration.class.getName());
        runner().run(context -> assertThat(context.getBeansOfType(RegistryFactory.class)).containsOnlyKeys("otlp"));
    }

    private void export(ProducerIdentity identity, String... properties) {
        runner().withPropertyValues(prefixed(properties)).run(context -> {
            MeterRegistry registry = context.getBean(RegistryFactory.class).create(identity, Clock.SYSTEM);
            registry.counter("orders.placed").increment();
            registry.close();
        });
    }

    private void withProperties(Consumer<OtlpExporterProperties> assertions, String... properties) {
        runner().withPropertyValues(prefixed(properties))
                .run(context -> assertions.accept(context.getBean(OtlpExporterProperties.class)));
    }

    private static ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OtlpExporterAutoConfiguration.class));
    }

    private static String[] prefixed(String... properties) {
        List<String> prefixed = new ArrayList<>();
        for (String property : properties) {
            prefixed.add(PREFIX + property);
        }
        return prefixed.toArray(new String[0]);
    }

    private String url() {
        return "http://localhost:" + collector.getAddress().getPort() + "/v1/metrics";
    }

    private Request received() throws InterruptedException {
        Request request = requests.poll(10, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        return request;
    }

    private void receive(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        if ("gzip".equals(exchange.getRequestHeaders().getFirst("Content-Encoding"))) {
            body = new GZIPInputStream(new ByteArrayInputStream(body)).readAllBytes();
        }
        requests.add(new Request(exchange.getRequestHeaders(), new String(body, ISO_8859_1)));
        exchange.sendResponseHeaders(200, -1);
        exchange.close();
    }

    private record Request(Headers headers, String body) {
    }
}
