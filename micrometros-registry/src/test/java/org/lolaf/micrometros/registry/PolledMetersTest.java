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
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.noop.NoopFunctionCounter;
import io.micrometer.core.instrument.noop.NoopFunctionTimer;
import io.micrometer.core.instrument.noop.NoopGauge;
import io.micrometer.core.instrument.noop.NoopLongTaskTimer;
import io.micrometer.core.instrument.noop.NoopTimeGauge;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.catalog.MeterType;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.slf4j.event.Level;

/**
 * The gauges and the function meters, which the poller reads.
 */
class PolledMetersTest {

    private static final Duration SOON = Duration.ofMillis(5);

    private static final Duration ONLY_AT_CLOSE = Duration.ofHours(1);

    @TempDir
    Path rootDirectory;

    private MicrometrosMeterRegistry registry;

    @BeforeEach
    void clearLogsBefore() {
        TestLoggerFactory.clearAll();
    }

    @AfterEach
    void closeRegistry() {
        if (registry != null) {
            registry.close();
        }
        TestLoggerFactory.clearAll();
    }

    @Test
    void a_gauge_reaches_the_consumer_with_its_description_and_follows_its_value() {
        registry = registry(SOON);
        AtomicInteger openOrders = new AtomicInteger(3);
        Gauge gauge = Gauge.builder("orders.open", openOrders, AtomicInteger::get)
                .description("The orders not filled yet")
                .baseUnit("orders")
                .tag("side", "buy")
                .register(registry);

        ConsumerProbe probe = probeOnceAdded(1);

        MeterDefinition definition = probe.added().get(0);
        assertThat(definition.type()).isEqualTo(MeterType.GAUGE);
        assertThat(definition.name()).isEqualTo("orders.open");
        assertThat(definition.description()).isEqualTo("The orders not filled yet");
        assertThat(definition.baseUnit()).isEqualTo("orders");
        assertThat(definition.tags()).containsExactly(Map.entry("side", "buy"));
        assertThat(probe.polled(0).get(PolledRow.VALUE)).isEqualTo(3);
        openOrders.set(8);
        assertThat(gauge.value()).as("the producer reads the value itself").isEqualTo(8);
        await().until(() -> probe.polled(0).get(PolledRow.VALUE) == 8);
    }

    @Test
    void a_time_gauge_is_carried_in_nanoseconds_and_without_a_unit() {
        registry = registry(SOON);
        TimeGauge gauge = TimeGauge.builder("uptime", () -> 1_500, TimeUnit.MILLISECONDS).register(registry);

        ConsumerProbe probe = probeOnceAdded(1);

        assertThat(probe.added().get(0).type()).isEqualTo(MeterType.TIME_GAUGE);
        assertThat(probe.added().get(0).baseUnit()).isNull();
        assertThat(probe.polled(0).get(PolledRow.VALUE)).isCloseTo(1_500_000_000, within(1.0));
        assertThat(gauge.value()).isEqualTo(1.5);
        assertThat(gauge.baseTimeUnit()).isEqualTo(TimeUnit.SECONDS);
        assertThat(gauge.getId().getBaseUnit()).isEqualTo("seconds");
    }

    @Test
    void a_function_counter_carries_its_total() {
        registry = registry(SOON);
        AtomicLong evictions = new AtomicLong(1_000_000);
        FunctionCounter counter = FunctionCounter.builder("cache.evictions", evictions, AtomicLong::get)
                .baseUnit("entries")
                .register(registry);

        ConsumerProbe probe = probeOnceAdded(1);

        assertThat(probe.added().get(0).type()).isEqualTo(MeterType.FUNCTION_COUNTER);
        assertThat(probe.added().get(0).baseUnit()).isEqualTo("entries");
        assertThat(probe.polled(0).get(PolledRow.VALUE)).isEqualTo(1_000_000);
        assertThat(counter.count()).isEqualTo(1_000_000);
    }

    @Test
    void a_function_timer_carries_its_count_and_its_total_time_in_nanoseconds() {
        registry = registry(SOON);
        FunctionTimer timer = FunctionTimer.builder("cache.gets", this, cache -> 40, cache -> 250,
                        TimeUnit.MILLISECONDS)
                .register(registry);

        ConsumerProbe probe = probeOnceAdded(1);

        assertThat(probe.added().get(0).type()).isEqualTo(MeterType.FUNCTION_TIMER);
        assertThat(probe.added().get(0).baseUnit()).isNull();
        assertThat(probe.polled(0).get(PolledRow.COUNT)).isEqualTo(40);
        assertThat(probe.polled(0).get(PolledRow.TOTAL_NANOS)).isCloseTo(250_000_000, within(1.0));
        assertThat(timer.count()).isEqualTo(40);
        assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isCloseTo(250, within(1e-6));
    }

    @Test
    void a_long_task_timer_carries_its_active_tasks_their_duration_and_the_longest() {
        MockClock clock = new MockClock();
        registry = new MicrometrosMeterRegistry(settings().pollingInterval(SOON).build(), clock);
        LongTaskTimer timer = LongTaskTimer.builder("batch").description("The batches").register(registry);
        LongTaskTimer.Sample first = timer.start();
        clock.add(3, TimeUnit.SECONDS);
        timer.start();
        clock.add(2, TimeUnit.SECONDS);

        ConsumerProbe probe = probeOnceAdded(1);

        assertThat(probe.added().get(0).type()).isEqualTo(MeterType.LONG_TASK_TIMER);
        assertThat(probe.added().get(0).description()).isEqualTo("The batches");
        assertThat(probe.added().get(0).baseUnit()).isNull();
        PolledRow row = probe.polled(0);
        await().untilAsserted(() -> {
            assertThat(row.get(PolledRow.COUNT)).isEqualTo(2);
            assertThat(row.get(PolledRow.TOTAL_NANOS)).isEqualTo(7e9);
            assertThat(row.get(PolledRow.MAX_NANOS)).isEqualTo(5e9);
        });
        assertThat(timer.activeTasks()).as("the producer reads its real values").isEqualTo(2);

        assertThat(first.stop()).isEqualTo(5_000_000_000L);

        await().untilAsserted(() -> {
            assertThat(row.get(PolledRow.COUNT)).isEqualTo(1);
            assertThat(row.get(PolledRow.TOTAL_NANOS)).isEqualTo(2e9);
            assertThat(row.get(PolledRow.MAX_NANOS)).isEqualTo(2e9);
        });
        assertThat(logged(Level.WARN)).isEmpty();
    }

    @Test
    void the_percentiles_and_the_histogram_of_a_long_task_timer_are_warned_of_once() {
        registry = registry(SOON);

        LongTaskTimer.builder("batch").publishPercentiles(0.99).register(registry);
        LongTaskTimer.builder("import").publishPercentileHistogram().register(registry);

        probeOnceAdded(2);
        assertThat(logged(Level.WARN)).singleElement().asString()
                .startsWith("Micrometros does not export the percentiles nor the histogram of a long task timer")
                .contains("'batch'");
    }

    @Test
    void closing_the_registry_carries_the_last_values_even_of_a_meter_never_polled_before() {
        registry = registry(ONLY_AT_CLOSE);
        AtomicInteger openOrders = new AtomicInteger(3);
        registry.gauge("orders.open", openOrders);
        ConsumerProbe probe = new ConsumerProbe(rootDirectory);
        assertThat(probe.added()).as("the consumer would export a zero").isEmpty();

        openOrders.set(5);
        registry.close();

        assertThat(probe.added()).containsOnlyKeys(0);
        assertThat(probe.polled(0).get(PolledRow.VALUE)).isEqualTo(5);
    }

    @Test
    void a_meter_removed_before_it_was_polled_never_reaches_the_consumer() {
        registry = registry(ONLY_AT_CLOSE);
        registry.remove(Gauge.builder("orders.open", () -> 1).register(registry));
        Gauge.builder("orders.filled", () -> 2).register(registry);
        ConsumerProbe probe = new ConsumerProbe(rootDirectory);

        registry.close();

        assertThat(probe.added().values()).extracting(MeterDefinition::name).containsExactly("orders.filled");
        assertThat(probe.removed()).isEmpty();
    }

    @Test
    void a_gauge_registered_again_is_removed_then_added_under_a_new_index() {
        registry = registry(SOON);
        Gauge first = Gauge.builder("orders.open", () -> 1).register(registry);
        ConsumerProbe probe = probeOnceAdded(1);

        registry.remove(first);
        Gauge.builder("orders.open", () -> 2).register(registry);

        await().until(() -> probe.added().size() == 2);
        assertThat(probe.removed()).containsExactly(0);
        assertThat(probe.polled(1).get(PolledRow.VALUE)).isEqualTo(2);
    }

    @Test
    void a_gauge_whose_object_is_gone_is_not_a_number() {
        registry = registry(SOON);
        registry.gauge("orders.open", new ArrayList<>(List.of("order")), List::size);
        ConsumerProbe probe = probeOnceAdded(1);

        await().until(() -> {
            System.gc();
            return Double.isNaN(probe.polled(0).get(PolledRow.VALUE));
        });
    }

    @Test
    void a_function_that_fails_is_warned_once_keeps_its_last_value_and_spares_the_others() {
        registry = registry(SOON);
        AtomicLong evictions = new AtomicLong(7);
        FunctionCounter.builder("cache.evictions", evictions, PolledMetersTest::failIfNegative).register(registry);
        ConsumerProbe probe = probeOnceAdded(1);

        evictions.set(-1);
        AtomicInteger openOrders = new AtomicInteger(1);
        registry.gauge("orders.open", openOrders);
        await().until(() -> probe.added().size() == 2);
        openOrders.set(2);
        await().until(() -> probe.polled(1).get(PolledRow.VALUE) == 2);

        assertThat(probe.polled(0).get(PolledRow.VALUE)).isEqualTo(7);
        evictions.set(9);
        await().until(() -> probe.polled(0).get(PolledRow.VALUE) == 9);
        assertThat(logged(Level.WARN)).singleElement().asString().contains("cache.evictions", "its function failed");
    }

    @Test
    void a_function_that_throws_an_error_does_not_stop_the_poller() {
        registry = registry(SOON);
        FunctionCounter.builder("broken", this, test -> {
            throw new StackOverflowError("Simulated");
        }).register(registry);
        AtomicInteger openOrders = new AtomicInteger(1);
        registry.gauge("orders.open", openOrders);

        ConsumerProbe probe = probeOnceAdded(1);
        openOrders.set(2);

        await().until(() -> probe.polled(0).get(PolledRow.VALUE) == 2);
        assertThat(logged(Level.WARN)).singleElement().asString().contains("broken", "its function failed");
    }

    @Test
    void a_function_that_blocks_never_blocks_the_application() throws InterruptedException {
        registry = registry(SOON);
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(1);
        Gauge blocking = Gauge.builder("remote.size", () -> {
            blocked.countDown();
            awaitQuietly(released);
            return 1;
        }).register(registry);
        assertThat(blocked.await(10, TimeUnit.SECONDS)).isTrue();

        registry.gauge("orders.open", new AtomicInteger(1));
        registry.remove(blocking);
        Thread.currentThread().interrupt();
        registry.close();

        assertThat(Thread.interrupted()).as("closing stops waiting when interrupted").isTrue();
        released.countDown();
        await().until(() -> pollerThreads() == 0);
    }

    @Test
    void a_meter_the_catalog_cannot_take_is_reported_and_spares_the_others() {
        registry = registry(SOON);
        Gauge.builder("n".repeat(300_000), () -> 1).register(registry);
        Gauge.builder("m".repeat(300_000), () -> 1).register(registry);
        Gauge.builder("orders.open", () -> 2).register(registry);

        ConsumerProbe probe = probeOnceAdded(1);

        assertThat(probe.added().get(0).name()).isEqualTo("orders.open");
        assertThat(logged(Level.ERROR)).singleElement().asString().contains("it is not exported");
    }

    @Test
    void the_poller_runs_only_with_a_polled_meter_and_until_the_registry_closes() {
        registry = registry(SOON);
        registry.timer("order.latency");
        registry.counter("orders");
        assertThat(pollerThreads()).isZero();

        registry.gauge("orders.open", new AtomicInteger(1));
        registry.gauge("orders.filled", new AtomicInteger(1));
        assertThat(pollerThreads()).isEqualTo(1);

        registry.close();
        assertThat(pollerThreads()).isZero();
    }

    @Test
    void a_registry_without_a_session_gives_polled_meters_that_do_nothing() throws IOException {
        Path notADirectory = Files.createFile(rootDirectory.resolve("a-file"));
        registry = new MicrometrosMeterRegistry(
                settings().rootDirectory(notADirectory).pollingInterval(SOON).build());

        assertThat(Gauge.builder("gauge", () -> 1).register(registry)).isInstanceOf(NoopGauge.class);
        assertThat(TimeGauge.builder("time.gauge", () -> 1, TimeUnit.SECONDS).register(registry))
                .isInstanceOf(NoopTimeGauge.class);
        assertThat(FunctionCounter.builder("counter", this, test -> 1).register(registry))
                .isInstanceOf(NoopFunctionCounter.class);
        assertThat(FunctionTimer.builder("timer", this, test -> 1, test -> 1, TimeUnit.SECONDS).register(registry))
                .isInstanceOf(NoopFunctionTimer.class);
        assertThat(LongTaskTimer.builder("batch").register(registry)).isInstanceOf(NoopLongTaskTimer.class);
        assertThat(pollerThreads()).isZero();
    }

    private MicrometrosMeterRegistry registry(Duration pollingInterval) {
        return new MicrometrosMeterRegistry(settings().pollingInterval(pollingInterval).build());
    }

    private MicrometrosSettings.MicrometrosSettingsBuilder settings() {
        return MicrometrosSettings.builder().applicationName("order-gateway").rootDirectory(rootDirectory);
    }

    private ConsumerProbe probeOnceAdded(int meterCount) {
        ConsumerProbe probe = new ConsumerProbe(rootDirectory);
        await().until(() -> probe.added().size() == meterCount);
        return probe;
    }

    private static double failIfNegative(AtomicLong value) {
        if (value.get() < 0) {
            throw new IllegalStateException("negative");
        }
        return value.get();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<String> logged(Level level) {
        return TestLoggerFactory.getAllLoggingEvents().stream()
                .filter(event -> event.getLevel() == level)
                .map(LoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    private static long pollerThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().equals("micrometros-poller"))
                .count();
    }
}
