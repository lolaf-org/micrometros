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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.noop.NoopCounter;
import io.micrometer.core.instrument.noop.NoopDistributionSummary;
import io.micrometer.core.instrument.noop.NoopMeter;
import io.micrometer.core.instrument.noop.NoopTimer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.catalog.DistributionDefinition;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.catalog.MeterType;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.core.session.SessionLock;
import org.lolaf.micrometros.registry.ConsumerProbe.Sample;
import org.lolaf.micrometros.registry.meter.MicrometrosCounter;
import org.lolaf.micrometros.registry.meter.MicrometrosDistributionSummary;
import org.lolaf.micrometros.registry.meter.MicrometrosTimer;
import org.slf4j.event.Level;

class MicrometrosMeterRegistryTest {

    @TempDir
    Path rootDirectory;

    private MockClock clock;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
        clock = new MockClock();
    }

    @AfterEach
    void clearLogs() {
        TestLoggerFactory.clearAll();
    }

    @Test
    void a_timer_writes_each_duration_as_a_sample_carrying_its_meter_and_its_time() {
        MicrometrosMeterRegistry registry = registry();
        Timer timer = registry.timer("order.latency");

        timer.record(250, TimeUnit.MILLISECONDS);
        clock.add(40, TimeUnit.MILLISECONDS);
        timer.record(Duration.ofNanos(17));

        assertThat(timer).isInstanceOf(MicrometrosTimer.class);
        assertThat(probe().drain())
                .extracting(Sample::meterIndex, Sample::sampleTime, Sample::value)
                .containsExactly(tuple(0, 0, 250_000_000L), tuple(0, 40, 17L));
    }

    @Test
    void a_timer_times_what_it_is_given_to_run() throws Exception {
        MicrometrosMeterRegistry registry = registry();
        Timer timer = registry.timer("order.latency");

        timer.record(() -> clock.add(1, TimeUnit.MILLISECONDS));
        assertThat(timer.record(() -> advanceAndReturn(2, "done"))).isEqualTo("done");
        assertThat(timer.recordCallable(() -> advanceAndReturn(3, "called"))).isEqualTo("called");
        assertThat(timer.record((BooleanSupplier) () -> advanceAndReturn(4, true))).isTrue();
        assertThat(timer.record((IntSupplier) () -> advanceAndReturn(5, 55))).isEqualTo(55);
        assertThat(timer.record((LongSupplier) () -> advanceAndReturn(6, 66L))).isEqualTo(66L);
        assertThat(timer.record((DoubleSupplier) () -> advanceAndReturn(7, 7.5))).isEqualTo(7.5);
        Timer.Sample started = Timer.start(registry);
        clock.add(8, TimeUnit.MILLISECONDS);
        started.stop(timer);

        assertThat(probe().drain())
                .extracting(Sample::value)
                .containsExactly(
                        1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L, 6_000_000L, 7_000_000L,
                        8_000_000L);
    }

    @Test
    void a_timer_still_records_what_fails() {
        MicrometrosMeterRegistry registry = registry();
        Timer timer = registry.timer("order.latency");

        assertThatThrownBy(() -> timer.record((Runnable) () -> {
            clock.add(9, TimeUnit.MILLISECONDS);
            throw new IllegalStateException("rejected");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(probe().drain()).extracting(Sample::value).containsExactly(9_000_000L);
    }

    @Test
    void a_distribution_summary_writes_each_amount_as_given() {
        MicrometrosMeterRegistry registry = registry();
        DistributionSummary summary =
                DistributionSummary.builder("order.size").baseUnit("bytes").scale(0.001).register(registry);

        summary.record(1_500.5);
        clock.add(3, TimeUnit.MILLISECONDS);
        summary.record(0);

        assertThat(summary).isInstanceOf(MicrometrosDistributionSummary.class);
        assertThat(probe().drain())
                .extracting(Sample::meterIndex, Sample::sampleTime, sample -> Double.longBitsToDouble(sample.value()))
                .containsExactly(tuple(0, 0, 1_500.5), tuple(0, 3, 0.0));
        assertThat(probe().added().get(0).scale()).isEqualTo(0.001);
        assertThat(probe().added().get(0).baseUnit()).isEqualTo("bytes");
    }

    @Test
    void a_negative_duration_or_amount_is_not_a_sample() {
        MicrometrosMeterRegistry registry = registry();

        registry.timer("order.latency").record(-1, TimeUnit.MILLISECONDS);
        registry.summary("order.size").record(-0.5);

        assertThat(probe().drain()).isEmpty();
    }

    @Test
    void a_counter_is_the_total_of_what_every_thread_added() throws Exception {
        MicrometrosMeterRegistry registry = registry();
        Counter counter = Counter.builder("orders").baseUnit("orders").register(registry);
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            threads.add(new Thread(() -> {
                for (int increment = 0; increment < 10_000; increment++) {
                    counter.increment();
                }
            }));
        }

        counter.increment(2.5);
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }

        assertThat(counter).isInstanceOf(MicrometrosCounter.class);
        assertThat(counter.count()).as("a counter reads its real total").isEqualTo(40_002.5);
        assertThat(probe().counter(0)).as("what the consumer reads").isEqualTo(40_002.5);
        assertThat(probe().added().get(0).type()).isEqualTo(MeterType.COUNTER);
        assertThat(probe().added().get(0).baseUnit()).isEqualTo("orders");
        assertThat(probe().drain()).as("an increment is not a sample").isEmpty();
    }

    @Test
    void threads_beyond_the_rings_still_count_through_the_shared_one() throws Exception {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(settings().rings(1).build(), clock);
        Counter counter = registry.counter("orders");
        counter.increment();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            threads.add(new Thread(() -> {
                for (int increment = 0; increment < 10_000; increment++) {
                    counter.increment();
                }
            }));
        }

        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }

        assertThat(counter.count()).isEqualTo(40_001);
    }

    @Test
    void the_catalog_describes_a_meter_as_the_application_defined_it() {
        MicrometrosMeterRegistry registry = registry();
        registry.config().commonTags("region", "eu");

        Timer.builder("order.latency")
                .description("From the order to its acknowledgement")
                .tag("side", "buy")
                .publishPercentiles(0.5, 0.99)
                .percentilePrecision(2)
                .publishPercentileHistogram()
                .serviceLevelObjectives(Duration.ofMillis(10))
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(5))
                .distributionStatisticExpiry(Duration.ofMinutes(1))
                .distributionStatisticBufferLength(5)
                .register(registry);

        MeterDefinition definition = probe().added().get(0);
        assertThat(definition.type()).isEqualTo(MeterType.TIMER);
        assertThat(definition.name()).isEqualTo("order.latency");
        assertThat(definition.description()).isEqualTo("From the order to its acknowledgement");
        assertThat(definition.baseUnit()).as("the consumer's registry chooses a timer's unit").isNull();
        assertThat(definition.tags()).containsExactly(Map.entry("region", "eu"), Map.entry("side", "buy"));
        assertThat(definition.distribution()).isEqualTo(DistributionDefinition.builder()
                .percentiles(new double[] {0.5, 0.99})
                .percentilePrecision(2)
                .percentileHistogram(true)
                .serviceLevelObjectives(new double[] {10_000_000})
                .minimumExpectedValue(1_000_000.0)
                .maximumExpectedValue(5_000_000_000.0)
                .expiry(Duration.ofMinutes(1))
                .bufferLength(5)
                .build());
    }

    @Test
    void what_the_application_left_unset_reaches_the_consumer_unset() {
        MicrometrosMeterRegistry registry = registry();

        registry.timer("order.latency");
        registry.summary("order.size");

        assertThat(probe().added().get(0).distribution())
                .as("Micrometer itself gives every timer its expected bounds, in any registry")
                .hasAllNullFieldsOrPropertiesExcept("minimumExpectedValue", "maximumExpectedValue");
        assertThat(probe().added().get(1).distribution()).hasAllNullFieldsOrProperties();
        assertThat(probe().added().get(1).scale()).isEqualTo(1);
    }

    @Test
    void the_filters_of_the_application_run_before_the_catalog() {
        MicrometrosMeterRegistry registry = registry();
        registry.config().meterFilter(MeterFilter.renameTag("order", "side", "direction"));
        registry.config().meterFilter(new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                return DistributionStatisticConfig.builder().percentiles(0.999).build().merge(config);
            }
        });
        registry.config().meterFilter(MeterFilter.denyNameStartsWith("debug"));

        registry.timer("order.latency", "side", "buy");
        Timer denied = registry.timer("debug.latency");

        assertThat(denied).isInstanceOf(NoopTimer.class);
        assertThat(probe().added()).hasSize(1);
        assertThat(probe().added().get(0).tags()).containsExactly(Map.entry("direction", "buy"));
        assertThat(probe().added().get(0).distribution().percentiles()).containsExactly(0.999);
    }

    @Test
    void a_meter_asked_for_again_is_the_same_and_is_entered_once() {
        MicrometrosMeterRegistry registry = registry();

        Timer first = registry.timer("order.latency", "side", "buy");
        Timer again = registry.timer("order.latency", "side", "buy");
        registry.timer("order.latency", "side", "sell");

        assertThat(again).isSameAs(first);
        assertThat(probe().added()).containsOnlyKeys(0, 1);
    }

    @Test
    void removing_a_meter_tells_the_consumer_and_the_same_name_starts_again_under_a_new_index() {
        MicrometrosMeterRegistry registry = registry();
        Timer removedTimer = registry.timer("order.latency");
        Counter counter = registry.counter("orders");
        DistributionSummary summary = registry.summary("order.size");

        registry.remove(removedTimer);
        registry.remove(counter);
        registry.remove(summary);
        registry.timer("order.latency").record(1, TimeUnit.NANOSECONDS);

        assertThat(probe().removed()).containsExactly(0, 1, 2);
        assertThat(probe().added()).containsOnlyKeys(0, 1, 2, 3);
        assertThat(probe().drain()).extracting(Sample::meterIndex).containsExactly(3);
    }

    @Test
    void a_timer_and_a_distribution_summary_read_as_zero_without_a_consumer() {
        MicrometrosMeterRegistry registry = registry();
        Timer timer = registry.timer("order.latency");
        DistributionSummary summary = registry.summary("order.size");

        timer.record(5, TimeUnit.SECONDS);
        summary.record(5);

        assertThat(timer.count()).isZero();
        assertThat(timer.totalTime(TimeUnit.SECONDS)).isZero();
        assertThat(timer.max(TimeUnit.SECONDS)).isZero();
        assertThat(timer.takeSnapshot().count()).isZero();
        assertThat(timer.baseTimeUnit()).isEqualTo(TimeUnit.SECONDS);
        assertThat(summary.count()).isZero();
        assertThat(summary.totalAmount()).isZero();
        assertThat(summary.max()).isZero();
        assertThat(summary.takeSnapshot().count()).isZero();
    }

    @Test
    void a_custom_meter_does_nothing_and_is_not_in_the_catalog() {
        MicrometrosMeterRegistry registry = registry();

        Meter custom = Meter.builder("custom", Meter.Type.OTHER, List.of()).register(registry);
        registry.remove(custom);

        assertThat(custom).isInstanceOf(NoopMeter.class);
        assertThat(probe().added()).isEmpty();
        assertThat(probe().removed()).isEmpty();
    }

    @Test
    void the_session_tells_the_consumer_who_the_producer_is() {
        clock.add(1_796_688_000_000L, TimeUnit.MILLISECONDS);
        new MicrometrosMeterRegistry(
                settings().instanceName("gw-1").attribute("service.version", "1.4.2").rings(3).ringCapacity(64).build(),
                clock);

        ConsumerProbe probe = probe();

        assertThat(probe.directory().getFileName().toString()).startsWith("order-gateway-gw-1-");
        assertThat(probe.file().identity().applicationName()).isEqualTo("order-gateway");
        assertThat(probe.file().identity().instanceName()).isEqualTo("gw-1");
        assertThat(probe.file().identity().attributes()).containsExactly(Map.entry("service.version", "1.4.2"));
        assertThat(probe.file().startTimeMillis()).isEqualTo(clock.wallTime());
        assertThat(probe.file().ringCount()).as("the rings asked for and the shared one").isEqualTo(4);
        assertThat(probe.file().ringCapacity()).isEqualTo(64);
        assertThat(probe.file().fullRingPolicy()).isEqualTo(FullRingPolicy.OVERWRITE_OLDEST);
    }

    @Test
    void an_attribute_without_a_value_is_left_out_and_warned_of() {
        new MicrometrosMeterRegistry(
                settings().attribute("service.version", null).attribute("env", "test").build(), clock);

        assertThat(probe().file().identity().attributes()).containsExactly(Map.entry("env", "test"));
        assertThat(TestLoggerFactory.getAllLoggingEvents()).extracting(LoggingEvent::getFormattedMessage)
                .contains("Micrometros does not export the attribute service.version: it has no value");
    }

    @Test
    void closing_the_registry_tells_the_consumer_no_more_samples_come() {
        MicrometrosMeterRegistry registry = registry();
        ConsumerProbe probe = probe();
        Path producerLock = probe.directory().resolve(SessionDirectories.PRODUCER_LOCK);
        assertThat(probe.file().isClosed()).isFalse();
        assertThat(SessionLock.tryAcquire(producerLock)).isEmpty();

        registry.close();
        registry.close();

        assertThat(probe.file().isClosed()).isTrue();
        assertThat(registry.isClosed()).isTrue();
        Optional<SessionLock> released = SessionLock.tryAcquire(producerLock);
        assertThat(released).isPresent();
        released.get().close();
    }

    @Test
    void a_starting_registry_deletes_the_sessions_of_its_application_that_ended_unread() {
        MicrometrosMeterRegistry ended = registry();
        Path endedDirectory = probe().directory();
        ended.close();
        new MicrometrosMeterRegistry(settings().applicationName("billing").build(), clock).close();
        clock.add(1, TimeUnit.MILLISECONDS);

        MicrometrosMeterRegistry started = registry();
        MicrometrosMeterRegistry startedNext = registry();

        assertThat(SessionDirectories.list(rootDirectory)).hasSize(3).doesNotContain(endedDirectory);
        assertThat(TestLoggerFactory.getAllLoggingEvents()).extracting(LoggingEvent::getFormattedMessage)
                .containsOnlyOnce(
                        "Micrometros deleted " + endedDirectory + ": its producer is gone and no consumer read it");
        started.close();
        startedNext.close();
    }

    @Test
    void a_registry_that_cannot_create_its_session_logs_one_error_and_records_nothing() throws IOException {
        Path notADirectory = Files.createFile(rootDirectory.resolve("a-file"));

        MicrometrosMeterRegistry registry =
                new MicrometrosMeterRegistry(settings().rootDirectory(notADirectory).build(), clock);
        Timer timer = registry.timer("order.latency");
        DistributionSummary summary = registry.summary("order.size");
        Counter counter = registry.counter("orders");
        timer.record(1, TimeUnit.SECONDS);
        summary.record(1);
        counter.increment();
        registry.remove(timer);
        registry.close();

        assertThat(timer).isInstanceOf(NoopTimer.class);
        assertThat(summary).isInstanceOf(NoopDistributionSummary.class);
        assertThat(counter).isInstanceOf(NoopCounter.class);
        assertThat(errors()).hasSize(1);
        assertThat(errors().get(0).getFormattedMessage()).contains("cannot create its session").contains("a-file");
        assertThat(errors().get(0).getThrowable()).isPresent();
    }

    @Test
    void a_meter_that_cannot_be_entered_in_the_catalog_records_nothing_and_the_others_go_on() throws IOException {
        MicrometrosMeterRegistry registry = registry();
        Timer timer = registry.timer("order.latency");
        ConsumerProbe probe = probe();
        deleteRecursively(probe.directory());

        Counter firstFailed = registry.counter("orders");
        Counter secondFailed = registry.counter("fills");
        firstFailed.increment();
        timer.record(1, TimeUnit.NANOSECONDS);

        assertThat(firstFailed).isInstanceOf(NoopCounter.class);
        assertThat(secondFailed).isInstanceOf(NoopCounter.class);
        assertThat(probe.drain()).as("the timer entered before the failure").hasSize(1);
        assertThat(errors()).as("one error, the next failures at debug level").hasSize(1);
        assertThat(errors().get(0).getFormattedMessage()).contains("orders").contains("records nothing");
    }

    @Test
    void a_meter_registered_by_an_interrupted_thread_records_and_leaves_it_interrupted() {
        Thread.currentThread().interrupt();
        MicrometrosMeterRegistry registry = registry();
        registry.counter("orders").increment();
        registry.timer("order.latency").record(1, TimeUnit.NANOSECONDS);

        assertThat(Thread.interrupted()).isTrue();
        ConsumerProbe probe = probe();
        assertThat(probe.counter(0)).isEqualTo(1);
        assertThat(probe.drain()).hasSize(1);
        assertThat(errors()).isEmpty();
    }

    @Test
    void a_meter_too_long_for_the_catalog_records_nothing_and_the_others_go_on() {
        MicrometrosMeterRegistry registry = registry();
        String endlessName = "n".repeat(300_000);

        Timer timer = registry.timer(endlessName);
        DistributionSummary summary = registry.summary(endlessName + ".size");
        Counter counter = registry.counter(endlessName + ".count");
        registry.timer("order.latency").record(1, TimeUnit.NANOSECONDS);

        assertThat(timer).isInstanceOf(NoopTimer.class);
        assertThat(summary).isInstanceOf(NoopDistributionSummary.class);
        assertThat(counter).isInstanceOf(NoopCounter.class);
        assertThat(errors()).hasSize(1);
        assertThat(probe().added()).containsOnlyKeys(0);
        assertThat(probe().drain()).extracting(Sample::meterIndex).containsExactly(0);
    }

    @Test
    void settings_out_of_range_are_refused_and_leave_nothing_behind() {
        assertThatThrownBy(() -> new MicrometrosMeterRegistry(settings().applicationName(" ").build(), clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("application name");
        assertThatThrownBy(() -> new MicrometrosMeterRegistry(settings().rings(0).build(), clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MicrometrosMeterRegistry(settings().ringCapacity(1_000).build(), clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("power of two");
        assertThatThrownBy(
                        () -> new MicrometrosMeterRegistry(settings().cachedClockPrecision(Duration.ZERO).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("precision");
        assertThatThrownBy(
                        () -> new MicrometrosMeterRegistry(settings().snapshotInterval(Duration.ofSeconds(-1)).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The snapshot interval must not be negative, not PT-1S");
        assertThatThrownBy(() -> new MicrometrosMeterRegistry(settings().pollingInterval(Duration.ZERO).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("polling interval");
        assertThat(rootDirectory).isEmptyDirectory();
    }

    @Test
    void under_the_drop_policy_a_full_ring_keeps_its_oldest_samples() {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(
                settings().ringCapacity(4).fullRingPolicy(FullRingPolicy.DROP_NEWEST).build(), clock);
        Timer timer = registry.timer("order.latency");

        for (int sample = 1; sample <= 6; sample++) {
            timer.record(sample, TimeUnit.NANOSECONDS);
        }

        ConsumerProbe probe = probe();
        assertThat(probe.file().fullRingPolicy()).isEqualTo(FullRingPolicy.DROP_NEWEST);
        assertThat(probe.drain()).extracting(Sample::value).containsExactly(1L, 2L, 3L, 4L);
        assertThat(probe.droppedSamples()).isEqualTo(2);
    }

    @Test
    void a_registry_built_without_a_clock_runs_on_the_system_one() {
        long before = System.currentTimeMillis();

        new MicrometrosMeterRegistry(settings().build()).timer("order.latency").record(1, TimeUnit.NANOSECONDS);

        assertThat(probe().file().startTimeMillis()).isBetween(before, System.currentTimeMillis());
        assertThat(probe().drain()).hasSize(1);
    }

    @Test
    void the_samples_take_their_time_from_the_cached_clock() throws InterruptedException {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(
                settings().cachedClock(true).cachedClockPrecision(Duration.ofHours(1)).build());

        List<Sample> samples = recordTwiceFiftyMillisecondsApart(registry);

        assertThat(samples.get(1).sampleTime()).isEqualTo(samples.get(0).sampleTime());
        registry.close();
    }

    @Test
    void the_samples_take_their_time_from_the_system_by_default() throws InterruptedException {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(
                settings().cachedClockPrecision(Duration.ofHours(1)).build());

        List<Sample> samples = recordTwiceFiftyMillisecondsApart(registry);

        assertThat(samples.get(1).sampleTime()).isGreaterThanOrEqualTo(samples.get(0).sampleTime() + 45);
        registry.close();
    }

    @Test
    void the_thread_of_the_cached_clock_runs_only_when_asked_for_and_until_the_registry_closes() {
        Set<Thread> before = clockThreads();

        new MicrometrosMeterRegistry(settings().build()).close();
        registry().close();
        assertThat(clockThreads()).isSubsetOf(before);

        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(settings().cachedClock(true).build());
        Set<Thread> started = clockThreads();
        started.removeAll(before);
        assertThat(started).singleElement().matches(Thread::isDaemon);

        registry.close();
        await().until(() -> started.stream().noneMatch(Thread::isAlive));
    }

    private List<Sample> recordTwiceFiftyMillisecondsApart(MicrometrosMeterRegistry registry)
            throws InterruptedException {
        Timer timer = registry.timer("order.latency");
        TimeUnit.MILLISECONDS.sleep(50);
        timer.record(1, TimeUnit.MILLISECONDS);
        TimeUnit.MILLISECONDS.sleep(50);
        timer.record(1, TimeUnit.MILLISECONDS);
        return probe().drain();
    }

    private static Set<Thread> clockThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().equals("micrometros-clock"))
                .collect(Collectors.toSet());
    }

    private MicrometrosMeterRegistry registry() {
        return new MicrometrosMeterRegistry(settings().build(), clock);
    }

    private MicrometrosSettings.MicrometrosSettingsBuilder settings() {
        return MicrometrosSettings.builder().applicationName("order-gateway").rootDirectory(rootDirectory);
    }

    private ConsumerProbe probe() {
        return new ConsumerProbe(rootDirectory);
    }

    private <T> T advanceAndReturn(long milliseconds, T result) {
        clock.add(milliseconds, TimeUnit.MILLISECONDS);
        return result;
    }

    private static List<LoggingEvent> errors() {
        return TestLoggerFactory.getAllLoggingEvents().stream()
                .filter(event -> event.getLevel() == Level.ERROR)
                .collect(Collectors.toList());
    }

    private static void deleteRecursively(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                Files.delete(file);
            }
        }
    }
}
