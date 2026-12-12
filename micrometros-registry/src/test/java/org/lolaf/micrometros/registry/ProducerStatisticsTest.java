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
package org.lolaf.micrometros.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.snapshot.MeterSnapshot;
import org.slf4j.event.Level;

/**
 * What the application reads of its timers and distribution summaries, the test writing the snapshots as a consumer
 * does.
 */
class ProducerStatisticsTest {

    @TempDir
    Path rootDirectory;

    private MicrometrosMeterRegistry registry;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
    }

    @AfterEach
    void tearDown() {
        registry.close();
        TestLoggerFactory.clearAll();
    }

    @Test
    void a_timer_reads_the_last_snapshot_the_consumer_wrote() {
        start(Duration.ofSeconds(10));
        Timer timer = Timer.builder("order.latency").publishPercentiles(0.5, 0.99).register(registry);

        probe().writeSnapshot(0, new MeterSnapshot(1, 1, 1, new double[] {1, 1}));
        probe().writeSnapshot(0, new MeterSnapshot(4, 100_000_000, 70_000_000, new double[] {10_000_000, 69_000_000}));

        assertThat(timer.count()).isEqualTo(4);
        assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(100);
        assertThat(timer.max(TimeUnit.MILLISECONDS)).isEqualTo(70);
        assertThat(timer.mean(TimeUnit.MILLISECONDS)).isEqualTo(25);
        HistogramSnapshot snapshot = timer.takeSnapshot();
        assertThat(snapshot.count()).isEqualTo(4);
        assertThat(snapshot.total(TimeUnit.MILLISECONDS)).isEqualTo(100);
        assertThat(snapshot.max(TimeUnit.MILLISECONDS)).isEqualTo(70);
        assertThat(snapshot.percentileValues())
                .extracting(ValueAtPercentile::percentile, value -> value.value(TimeUnit.MILLISECONDS))
                .containsExactly(tuple(0.5, 10.0), tuple(0.99, 69.0));
        assertThat(snapshot.histogramCounts()).isEmpty();
    }

    @Test
    void a_distribution_summary_reads_the_last_snapshot_the_consumer_wrote() {
        start(Duration.ofSeconds(10));
        registry.timer("order.latency");
        DistributionSummary summary = registry.summary("order.size");

        probe().writeSnapshot(1, new MeterSnapshot(2, 7.5, 5.5, new double[0]));

        assertThat(summary.count()).isEqualTo(2);
        assertThat(summary.totalAmount()).isEqualTo(7.5);
        assertThat(summary.max()).isEqualTo(5.5);
        assertThat(summary.takeSnapshot().total()).isEqualTo(7.5);
        assertThat(summary.takeSnapshot().percentileValues()).isEmpty();
        assertThat(registry.timer("order.latency").count()).as("the other meter").isZero();
    }

    @Test
    void the_consumer_is_told_how_often_the_application_wants_them() {
        start(Duration.ofMillis(2_500));

        assertThat(probe().file().snapshotInterval()).isEqualTo(Duration.ofMillis(2_500));
    }

    @Test
    void without_an_interval_the_meters_have_no_place_for_them() {
        start(Duration.ZERO);

        Timer timer = registry.timer("order.latency");
        registry.summary("order.size");

        assertThat(probe().added().get(0).snapshotRowIndex()).isNull();
        assertThat(probe().added().get(1).snapshotRowIndex()).isNull();
        assertThat(probe().directory().resolve("snapshots-0")).doesNotExist();
        assertThat(timer.takeSnapshot().count()).isZero();
    }

    @Test
    void a_meter_with_no_place_left_for_its_statistics_still_records() throws IOException {
        start(Duration.ofSeconds(10));
        Files.createFile(probe().directory().resolve("snapshots-0"));

        Timer timer = registry.timer("order.latency");
        timer.record(Duration.ofMillis(10));
        registry.summary("order.size").record(5);

        assertThat(probe().added().get(0).snapshotRowIndex()).isNull();
        assertThat(probe().drain()).hasSize(2);
        assertThat(timer.count()).isZero();
        assertThat(TestLoggerFactory.getAllLoggingEvents().stream()
                        .filter(event -> event.getLevel() == Level.WARN)
                        .map(LoggingEvent::getFormattedMessage)
                        .collect(Collectors.toList()))
                .singleElement().asString()
                .startsWith("Micrometros cannot give the application the statistics of");
    }

    private void start(Duration snapshotInterval) {
        registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("order-gateway")
                .rootDirectory(rootDirectory)
                .snapshotInterval(snapshotInterval)
                .build());
    }

    private ConsumerProbe probe() {
        return new ConsumerProbe(rootDirectory);
    }
}
