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
package org.lolaf.micrometros.consumer.exporter.prometheus;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.prometheus.metrics.expositionformats.PrometheusTextFormatWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.slf4j.LoggerFactory;

class PrometheusExporterTest {

    private Logger logger;

    private ListAppender<ILoggingEvent> logs;

    private PrometheusExporter exporter;

    @BeforeEach
    void setUp() {
        logs = new ListAppender<>();
        logs.start();
        logger = (Logger) LoggerFactory.getLogger("org.lolaf.micrometros.consumer.exporter.prometheus");
        logger.addAppender(logs);
        exporter = exporter(List.of(), Map.of());
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
    }

    @Test
    void every_application_is_on_one_page_with_labels_that_tell_them_apart() throws IOException {
        producer("orders", "host1").counter("requests", "uri", "/a").increment(2);
        producer("orders", "host2").counter("requests", "uri", "/a").increment(3);
        producer("billing", "host1").counter("requests").increment(5);

        assertThat(page()).containsOnlyOnce("# TYPE requests_total counter").contains(lines(
                "requests_total{application=\"billing\",instance=\"host1\"} 5.0",
                "requests_total{application=\"orders\",instance=\"host1\",uri=\"/a\"} 2.0",
                "requests_total{application=\"orders\",instance=\"host2\",uri=\"/a\"} 3.0"));
    }

    @Test
    void an_application_that_ends_leaves_the_page() throws IOException {
        MeterRegistry orders = producer("orders", "host1");
        orders.counter("requests").increment();
        producer("billing", "host1").counter("requests").increment();

        orders.close();

        assertThat(page()).contains("billing").doesNotContain("orders");
    }

    @Test
    void an_application_started_again_replaces_the_one_still_closing() throws IOException {
        producer("orders", "host1").counter("requests").increment(100);
        producer("orders", "host1").counter("requests").increment(1);

        assertThat(series("requests_total")).containsExactly(
                "requests_total{application=\"orders\",instance=\"host1\"} 1.0");
        assertThat(logged()).containsExactly(
                "Micrometros already exports an application orders of instance host1 to Prometheus: if both are running,"
                        + " give each an instance name of its own, or only one is shown");
    }

    @Test
    void the_attributes_of_an_application_are_in_target_info() throws IOException {
        exporter.create(orders().attribute("service.version", "4.2").attribute("service_version", "4.2").build(),
                Clock.SYSTEM).counter("requests").increment();

        assertThat(series("target_info")).containsExactly(
                "target_info{application=\"orders\",instance=\"host1\",service_version=\"4.2\"} 1");
        assertThat(series("requests_total")).containsExactly(
                "requests_total{application=\"orders\",instance=\"host1\"} 1.0");
    }

    @Test
    void the_labels_asked_for_are_on_every_metric() throws IOException {
        exporter = exporter(List.of("service.version", "unknown", "environment"),
                Map.of("environment", "prod", "data.center", "paris"));
        exporter.create(orders().attribute("service.version", "4.2").attribute("environment", "dev").build(),
                Clock.SYSTEM).counter("requests").increment();

        assertThat(series("requests_total")).containsExactly("requests_total{application=\"orders\","
                + "data_center=\"paris\",environment=\"prod\",instance=\"host1\",service_version=\"4.2\"} 1.0");
    }

    @Test
    void the_labels_of_the_application_and_of_the_instance_are_renamed() throws IOException {
        exporter = new PrometheusExporter(new PrometheusExporterProperties(
                "/metrics", Duration.ofMinutes(1), true, "app", "node", List.of(), Map.of()));
        producer("orders", "host1").counter("requests").increment();

        assertThat(series("requests_total")).containsExactly("requests_total{app=\"orders\",node=\"host1\"} 1.0");
    }

    @Test
    void the_descriptions_are_left_out_when_unwanted() throws IOException {
        exporter = new PrometheusExporter(new PrometheusExporterProperties(
                "/metrics", Duration.ofMinutes(1), false, "application", "instance", List.of(), Map.of()));
        Counter.builder("requests").description("All of them").register(producer("orders", "host1")).increment();

        assertThat(page()).contains("requests_total").doesNotContain("All of them");
    }

    @Test
    void a_timer_with_buckets_in_one_application_only_is_a_histogram_for_both() throws IOException {
        timerWithoutBuckets(producer("billing", "host1"));
        timerWithBucket(producer("orders", "host1"));
        timerWithoutBuckets(producer("stock", "host1"));

        assertThat(page()).containsOnlyOnce("# TYPE latency_seconds histogram").contains(lines(
                "latency_seconds_bucket{application=\"billing\",instance=\"host1\",le=\"+Inf\"} 1",
                "latency_seconds_count{application=\"billing\",instance=\"host1\"} 1",
                "latency_seconds_sum{application=\"billing\",instance=\"host1\"} 2.0",
                "latency_seconds_bucket{application=\"orders\",instance=\"host1\",le=\"1.0\"} 0",
                "latency_seconds_bucket{application=\"orders\",instance=\"host1\",le=\"+Inf\"} 1",
                "latency_seconds_count{application=\"orders\",instance=\"host1\"} 1",
                "latency_seconds_sum{application=\"orders\",instance=\"host1\"} 2.0",
                "latency_seconds_bucket{application=\"stock\",instance=\"host1\",le=\"+Inf\"} 1",
                "latency_seconds_count{application=\"stock\",instance=\"host1\"} 1"));
        assertThat(logged()).isEmpty();
    }

    @Test
    void percentiles_lost_to_another_application_s_buckets_are_logged_once() throws IOException {
        Timer.builder("latency").publishPercentiles(0.5).register(producer("billing", "host1"))
                .record(Duration.ofSeconds(2));
        timerWithBucket(producer("orders", "host1"));

        page();
        page();

        assertThat(logged()).containsExactly("Micrometros does not export the percentiles of latency_seconds to"
                + " Prometheus: another application has a histogram of that name");
    }

    @Test
    void a_metric_whose_type_differs_is_exported_for_the_oldest_application() throws IOException {
        producer("orders", "host1").counter("queue").increment(4);
        MeterRegistry billing = producer("billing", "host1");
        billing.gauge("queue", 7);
        billing.counter("requests").increment();

        assertThat(series("queue")).containsExactly("queue_total{application=\"orders\",instance=\"host1\"} 4.0");
        assertThat(series("requests_total")).hasSize(1);
        assertThat(logged()).containsExactly("Micrometros does not export the metric queue of every application to"
                + " Prometheus: its type is not the same in all of them");
    }

    @Test
    void an_application_that_cannot_be_exported_does_not_hide_the_others() throws IOException {
        MeterRegistry orders = producer("orders", "host1");
        orders.counter("requests", "http.uri", "/a").increment();
        orders.counter("requests", "http_uri", "/a").increment();
        producer("billing", "host1").counter("requests").increment();

        page();

        assertThat(series("requests_total")).containsExactly(
                "requests_total{application=\"billing\",instance=\"host1\"} 1.0");
        assertThat(logged()).containsExactly("Micrometros cannot export orders of instance host1 to Prometheus");
    }

    private static PrometheusExporter exporter(List<String> attributeLabels, Map<String, String> labels) {
        return new PrometheusExporter(new PrometheusExporterProperties(
                "/metrics", Duration.ofMinutes(1), true, "application", "instance", attributeLabels, labels));
    }

    private MeterRegistry producer(String application, String instance) {
        return exporter.create(
                ProducerIdentity.builder().applicationName(application).instanceName(instance).build(), Clock.SYSTEM);
    }

    private static ProducerIdentity.ProducerIdentityBuilder orders() {
        return ProducerIdentity.builder().applicationName("orders").instanceName("host1");
    }

    private static void timerWithBucket(MeterRegistry producer) {
        Timer.builder("latency").serviceLevelObjectives(Duration.ofSeconds(1)).register(producer)
                .record(Duration.ofSeconds(2));
    }

    private static void timerWithoutBuckets(MeterRegistry producer) {
        producer.timer("latency").record(Duration.ofSeconds(2));
    }

    private String page() throws IOException {
        ByteArrayOutputStream page = new ByteArrayOutputStream();
        PrometheusTextFormatWriter.create().write(page, exporter.scrape());
        return page.toString(UTF_8);
    }

    private Stream<String> series(String prefix) throws IOException {
        return page().lines().filter(line -> line.startsWith(prefix));
    }

    private List<String> logged() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static String lines(String... lines) {
        return String.join("\n", Arrays.asList(lines)) + "\n";
    }
}
