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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * The statistics an application reads of its own meters, which the consumer computes.
 */
class ProducerStatisticsTest {

    private static final Duration WAIT = Duration.ofSeconds(10);

    private static final int METERS = 20;

    private static final Duration SHORT = Duration.ofMillis(20);

    /**
     * Only the snapshots written when the consumer closes the session count.
     */
    private static final Duration NEVER_REACHED = Duration.ofHours(1);

    @TempDir
    Path rootDirectory;

    private MicrometrosMeterRegistry producer;

    private MicrometrosConsumer consumer;

    private List<MeterRegistry> targetRegistries;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
        targetRegistries = new CopyOnWriteArrayList<>();
    }

    @AfterEach
    void tearDown() {
        consumer.close();
        producer.close();
        TestLoggerFactory.clearAll();
    }

    /**
     * In one snapshot, after the last sample: Micrometer may leave a sample recorded while it computes percentiles out
     * of them until the next one.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void the_application_reads_the_statistics_micrometer_would_have_computed(int recorders) {
        produce(NEVER_REACHED);
        consume(recorders);
        MeterRegistry micrometer = prometheus(Clock.SYSTEM);
        recordEverything(micrometer);
        recordEverything(producer);

        consumer.close();

        for (int meter = 0; meter < METERS; meter++) {
            String number = Integer.toString(meter);
            Timer expected = micrometer.get("orders.latency").tag("meter", number).timer();
            Timer timer = producer.get("orders.latency").tag("meter", number).timer();
            assertThat(timer.count()).isEqualTo(expected.count());
            assertThat(timer.totalTime(TimeUnit.SECONDS)).isEqualTo(expected.totalTime(TimeUnit.SECONDS));
            assertThat(timer.max(TimeUnit.SECONDS)).isEqualTo(expected.max(TimeUnit.SECONDS));
            assertSameStatistics(timer.takeSnapshot(), expected.takeSnapshot());
            assertSameStatistics(
                    producer.get("orders.size").tag("meter", number).summary().takeSnapshot(),
                    micrometer.get("orders.size").tag("meter", number).summary().takeSnapshot());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_consumer_that_closes_leaves_everything_it_read(int recorders) {
        produce(NEVER_REACHED);
        consume(recorders);
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        latency.record(Duration.ofMillis(30));

        consumer.close();

        assertThat(latency.count()).isEqualTo(2);
        assertThat(latency.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(40);
    }

    @Test
    void an_application_that_closed_its_registry_can_still_read_everything_it_recorded() {
        produce(NEVER_REACHED);
        consume(1);
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));

        producer.close();

        await().atMost(WAIT).untilAsserted(() -> assertThat(latency.count()).isEqualTo(1));
        await().atMost(WAIT).untilAsserted(() -> assertThat(rootDirectory).isEmptyDirectory());
    }

    @Test
    void the_statistics_start_again_with_the_consumer() {
        produce(SHORT);
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        latency.record(Duration.ofMillis(20));
        consume(1);
        await().atMost(WAIT).untilAsserted(() -> assertThat(latency.count()).isEqualTo(2));
        consumer.close();
        latency.record(Duration.ofMillis(30));
        assertThat(latency.count()).as("while no consumer runs").isEqualTo(2);

        consume(1);

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(latency.count()).isEqualTo(1);
            assertThat(latency.max(TimeUnit.MILLISECONDS)).isEqualTo(30);
        });
    }

    @Test
    void a_removed_meter_keeps_its_last_statistics_and_the_others_go_on() {
        produce(SHORT);
        consume(1);
        Timer removed = producer.timer("orders.latency");
        Timer kept = producer.timer("payments.latency");
        removed.record(Duration.ofMillis(10));
        await().atMost(WAIT).untilAsserted(() -> assertThat(removed.count()).isEqualTo(1));

        producer.remove(removed);
        await().atMost(WAIT).until(() -> targetRegistries.get(0).find("orders.latency").timer() == null);
        kept.record(Duration.ofMillis(20));

        await().atMost(WAIT).untilAsserted(() -> assertThat(kept.count()).isEqualTo(1));
        assertThat(removed.count()).isEqualTo(1);
    }

    @Test
    void a_percentile_the_target_registry_does_not_compute_is_not_a_number() {
        produce(SHORT);
        consume(1, new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                return DistributionStatisticConfig.builder().percentiles(0.99).build().merge(config);
            }
        });
        Timer latency = Timer.builder("orders.latency").publishPercentiles(0.5, 0.99).register(producer);

        latency.record(Duration.ofMillis(10));

        await().atMost(WAIT).untilAsserted(() -> {
            ValueAtPercentile[] values = latency.takeSnapshot().percentileValues();
            assertThat(values).extracting(ValueAtPercentile::percentile).containsExactly(0.5, 0.99);
            assertThat(values[0].value()).isNaN();
            assertThat(values[1].value(TimeUnit.MILLISECONDS)).isCloseTo(10, within(1.0));
        });
    }

    @Test
    void a_meter_whose_statistics_cannot_be_given_back_is_still_exported() throws IOException {
        produce(SHORT);
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        Files.delete(SessionDirectories.list(rootDirectory).get(0).resolve("snapshots-0"));

        consume(1);

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(targetRegistries).hasSize(1);
            assertThat(targetRegistries.get(0).find("orders.latency").timers()).hasSize(1)
                    .allMatch(timer -> timer.count() == 1);
        });
        assertThat(latency.count()).isZero();
        assertThat(TestLoggerFactory.getAllLoggingEvents()).extracting(LoggingEvent::getFormattedMessage)
                .anyMatch(message ->
                        message.startsWith("Micrometros cannot give the statistics of orders.latency back"));
    }

    @Test
    void the_consumer_has_no_snapshot_thread_when_no_application_wants_them() {
        produce(Duration.ZERO);
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));

        consume(1);

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(targetRegistries).hasSize(1);
            assertThat(targetRegistries.get(0).find("orders.latency").timers()).hasSize(1)
                    .allMatch(timer -> timer.count() == 1);
        });
        assertThat(snapshotThreads()).isZero();
        assertThat(latency.count()).isZero();
    }

    @Test
    void the_snapshot_thread_ends_with_the_consumer() {
        produce(SHORT);
        consume(1);
        await().atMost(WAIT).until(() -> snapshotThreads() == 1);

        consumer.close();

        await().atMost(WAIT).until(() -> snapshotThreads() == 0);
    }

    private static void recordEverything(MeterRegistry registry) {
        for (int meter = 0; meter < METERS; meter++) {
            String number = Integer.toString(meter);
            Timer timer = Timer.builder("orders.latency")
                    .tag("meter", number)
                    .publishPercentiles(0.5, 0.9, 0.99)
                    .serviceLevelObjectives(Duration.ofMillis(50))
                    .register(registry);
            DistributionSummary summary = DistributionSummary.builder("orders.size")
                    .tag("meter", number)
                    .scale(0.5)
                    .publishPercentiles(0.75)
                    .register(registry);
            for (int sample = 1; sample <= 100; sample++) {
                timer.record(Duration.ofMillis(sample + meter));
                summary.record(sample * 3 + meter);
            }
        }
    }

    private static void assertSameStatistics(HistogramSnapshot actual, HistogramSnapshot expected) {
        assertThat(actual.count()).isEqualTo(expected.count()).isPositive();
        assertThat(actual.total()).isEqualTo(expected.total());
        assertThat(actual.max()).isEqualTo(expected.max());
        assertThat(actual.percentileValues()).extracting(ValueAtPercentile::toString)
                .containsExactly(List.of(expected.percentileValues()).stream()
                        .map(ValueAtPercentile::toString).toArray(String[]::new));
    }

    private static long snapshotThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().equals("micrometros-snapshots"))
                .count();
    }

    private void produce(Duration snapshotInterval) {
        producer = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .rootDirectory(rootDirectory)
                .snapshotInterval(snapshotInterval)
                .build());
    }

    private void consume(int recorders, MeterFilter... filters) {
        consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).recorders(recorders).build(),
                (identity, sampleClock) -> targetRegistry(identity, sampleClock, filters),
                new SimpleMeterRegistry());
        consumer.start();
    }

    private MeterRegistry targetRegistry(ProducerIdentity identity, Clock sampleClock, MeterFilter... filters) {
        MeterRegistry registry = prometheus(sampleClock);
        for (MeterFilter filter : filters) {
            registry.config().meterFilter(filter);
        }
        targetRegistries.add(registry);
        return registry;
    }

    private static MeterRegistry prometheus(Clock clock) {
        return new PrometheusMeterRegistry(PrometheusConfig.DEFAULT, new PrometheusRegistry(), clock);
    }
}
