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
package org.lolaf.micrometros.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * A producer recording in one process while the consumer of another exports to Prometheus.
 */
class TwoProcessesTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    /**
     * Long enough for the rings to overflow.
     */
    private static final Duration BEFORE_A_LATE_CONSUMER = Duration.ofMillis(500);

    private static final int SAMPLES_PER_ROUND = 2 * RecordingProducer.METERS;

    private static final int RING_TURNS = 3;

    @TempDir
    Path rootDirectory;

    private List<PrometheusMeterRegistry> targetRegistries;

    private SimpleMeterRegistry healthRegistry;

    private MicrometrosConsumer consumer;

    @BeforeEach
    void setUp() {
        targetRegistries = new CopyOnWriteArrayList<>();
        healthRegistry = new SimpleMeterRegistry();
    }

    @AfterEach
    void tearDown() {
        consumer.close();
    }

    /**
     * Nothing is lost on a machine fast enough, and then the meters' exact counts follow from their total.
     */
    @ParameterizedTest
    @CsvSource({"OVERWRITE_OLDEST, 1", "OVERWRITE_OLDEST, 3", "DROP_NEWEST, 1", "DROP_NEWEST, 3"})
    void what_a_process_records_another_exports_meanwhile(FullRingPolicy policy, int recorders) throws Exception {
        consume(recorders);
        try (RecordingProducer producer =
                RecordingProducer.start(rootDirectory, policy, RecordingProducer.THREADS)) {
            await().atMost(WAIT).until(() -> !targetRegistries.isEmpty());
            producer.startRecording();
            awaitRingsGoneRound();
            assertThat(producer.isAlive()).isTrue();

            assertExports(producer.stopRecording());
            await().atMost(WAIT).untilAsserted(
                    () -> assertThat(producer.readSampleCount()).isEqualTo(exportedSamples()));

            assertThat(producer.stop()).isZero();
        }
        assertSessionEnded();
    }

    @ParameterizedTest
    @EnumSource(FullRingPolicy.class)
    void what_is_lost_to_a_late_consumer_or_a_shared_ring_is_counted(FullRingPolicy policy) throws Exception {
        try (RecordingProducer producer = RecordingProducer.start(rootDirectory, policy, 2)) {
            producer.startRecording();
            Thread.sleep(BEFORE_A_LATE_CONSUMER.toMillis());
            consume(1);
            awaitRingsGoneRound();

            assertExports(producer.stopRecording());

            assertThat(unrecordedSamples()).isPositive();
            assertThat(producer.stop()).isZero();
        }
        assertSessionEnded();
    }

    /**
     * The same metrics as Micrometer's own registry exports, with the values of the other process.
     */
    @Test
    void the_jvm_metrics_of_a_process_are_exported_by_another() throws Exception {
        PrometheusMeterRegistry ownRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        JvmMetricsProducer.bindJvmMetrics(ownRegistry);
        consume(1);
        Process producer = JvmMetricsProducer.start(rootDirectory);
        try {
            await().atMost(WAIT).untilAsserted(() -> {
                assertThat(targetRegistries).hasSize(1);
                assertThat(metadata(targetRegistries.get(0))).isEqualTo(metadata(ownRegistry));
            });
            double startTime = producer.info().startInstant().orElseThrow().toEpochMilli() / 1_000.0;
            assertThat(exported("process_start_time_seconds")).isCloseTo(startTime, within(5.0));
            assertThat(exported("jvm_classes_loaded_classes")).isPositive();
            double uptime = exported("process_uptime_seconds");
            await().atMost(WAIT).until(() -> exported("process_uptime_seconds") > uptime);

            producer.getOutputStream().close();

            assertThat(producer.waitFor()).isZero();
        } finally {
            producer.destroyForcibly();
        }
        assertSessionEnded();
    }

    private void awaitRingsGoneRound() {
        await().atMost(WAIT).until(() -> exportedSamples()
                > RING_TURNS * RecordingProducer.THREADS * RecordingProducer.RING_CAPACITY);
    }

    private void assertExports(long rounds) {
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(exportedSamples() + unrecordedSamples()).isEqualTo(rounds * SAMPLES_PER_ROUND);
            for (int meter = 1; meter <= RecordingProducer.METERS; meter++) {
                assertThat(exported("orders_placed_total", meter)).isEqualTo(rounds);
            }
        });
        for (int meter = 1; meter <= RecordingProducer.METERS; meter++) {
            assertExportsOnlyItsValue("orders_latency_seconds", meter, meter / 1_000.0, rounds);
            assertExportsOnlyItsValue("orders_size", meter, meter, rounds);
        }
    }

    private void assertSessionEnded() {
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(targetRegistries).singleElement().matches(MeterRegistry::isClosed);
            assertThat(rootDirectory).isEmptyDirectory();
        });
    }

    private void consume(int recorders) {
        consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).recorders(recorders).build(),
                this::targetRegistry,
                healthRegistry);
        consumer.start();
    }

    private MeterRegistry targetRegistry(ProducerIdentity identity, Clock sampleClock) {
        PrometheusMeterRegistry registry =
                new PrometheusMeterRegistry(PrometheusConfig.DEFAULT, new PrometheusRegistry(), sampleClock);
        targetRegistries.add(registry);
        return registry;
    }

    /**
     * A sample that went to another meter, or that was read half written, would show in the count, the total or
     * the maximum.
     */
    private void assertExportsOnlyItsValue(String name, int meter, double value, long rounds) {
        double count = exported(name + "_count", meter);
        assertThat(count).isPositive().isLessThanOrEqualTo(rounds);
        assertThat(exported(name + "_sum", meter)).isCloseTo(count * value, within(1e-6 * count * value));
        assertThat(exported(name + "_max", meter)).isEqualTo(value);
    }

    private long exportedSamples() {
        return (long) IntStream.rangeClosed(1, RecordingProducer.METERS)
                .mapToDouble(meter -> exported("orders_latency_seconds_count", meter)
                        + exported("orders_size_count", meter))
                .sum();
    }

    /**
     * @return what Prometheus would read, or zero if the meter is not exported yet
     */
    private double exported(String name, int meter) {
        return exported(name + "{meter=\"" + meter + "\"}");
    }

    private double exported(String seriesName) {
        String series = seriesName + " ";
        return targetRegistries.stream()
                .flatMap(registry -> registry.scrape().lines())
                .filter(line -> line.startsWith(series))
                .mapToDouble(line -> Double.parseDouble(line.substring(series.length())))
                .sum();
    }

    /**
     * @return the name, the type and the description of each metric
     */
    private static List<String> metadata(PrometheusMeterRegistry registry) {
        return registry.scrape().lines().filter(line -> line.startsWith("#")).sorted().collect(Collectors.toList());
    }

    private long unrecordedSamples() {
        return (long) List.of("lost", "dropped", "expired").stream()
                .flatMap(outcome ->
                        healthRegistry.find("micrometros.consumer.samples." + outcome).functionCounters().stream())
                .mapToDouble(FunctionCounter::count)
                .sum();
    }
}
