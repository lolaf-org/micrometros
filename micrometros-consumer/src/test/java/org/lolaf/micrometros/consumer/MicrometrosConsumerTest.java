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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import io.micrometer.core.instrument.search.MeterNotFoundException;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.consumer.idling.FixedIdleStrategy;
import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.core.session.SessionLock;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;
import org.slf4j.event.Level;

class MicrometrosConsumerTest {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @TempDir
    Path rootDirectory;

    private MockClock clock;

    private List<MicrometrosMeterRegistry> producers;

    private List<ProducerIdentity> identities;

    private List<MeterRegistry> targetRegistries;

    private SimpleMeterRegistry healthRegistry;

    private MicrometrosConsumer consumer;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
        clock = new MockClock();
        clock.add(Duration.ofDays(20_000));
        producers = new CopyOnWriteArrayList<>();
        identities = new CopyOnWriteArrayList<>();
        targetRegistries = new CopyOnWriteArrayList<>();
        healthRegistry = new SimpleMeterRegistry();
    }

    @AfterEach
    void tearDown() {
        if (consumer != null) {
            consumer.close();
        }
        producers.forEach(MeterRegistry::close);
    }

    @Test
    void the_meters_a_producer_records_reach_its_target_registry() {
        MicrometrosMeterRegistry producer = producer("orders");
        consume();

        Timer latency = producer.timer("orders.latency", "route", "/orders");
        latency.record(Duration.ofMillis(10));
        latency.record(Duration.ofMillis(30));
        DistributionSummary.builder("orders.size").baseUnit("bytes").scale(2).register(producer).record(5);
        producer.counter("orders.placed").increment(3.5);

        eventually().untilAsserted(() -> {
            Timer target = targetRegistry().get("orders.latency").tag("route", "/orders").timer();
            assertThat(target.count()).isEqualTo(2);
            assertThat(target.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(40);
            assertThat(target.max(TimeUnit.MILLISECONDS)).isEqualTo(30);
            DistributionSummary size = targetRegistry().get("orders.size").summary();
            assertThat(size.count()).isEqualTo(1);
            assertThat(size.totalAmount()).isEqualTo(10);
            assertThat(size.getId().getBaseUnit()).isEqualTo("bytes");
            assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(3.5);
        });
    }

    @Test
    void the_registry_factory_is_given_the_producer_identity() {
        producer("orders");

        consume();

        eventually().untilAsserted(() -> assertThat(identities).containsExactly(ProducerIdentity.builder()
                .applicationName("orders")
                .instanceName("orders-1")
                .attribute("service.version", "1.4.2")
                .build()));
    }

    @Test
    void the_target_clock_follows_the_samples() {
        MicrometrosMeterRegistry producer = producer("orders");
        consume();
        Timer latency = producer.timer("orders.latency");

        clock.add(Duration.ofSeconds(5));
        latency.record(Duration.ofMillis(10));

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(targetRegistry().config().clock().wallTime()).isEqualTo(clock.wallTime());
        });
    }

    @Test
    void the_target_meter_has_the_statistics_the_application_asked_for() {
        MicrometrosMeterRegistry producer = producer("orders");
        consume();

        Timer latency = Timer.builder("orders.latency")
                .publishPercentiles(0.5, 0.99)
                .serviceLevelObjectives(Duration.ofMillis(100))
                .register(producer);
        latency.record(Duration.ofMillis(50));
        Timer plain = producer.timer("orders.plain");
        plain.record(Duration.ofMillis(50));

        eventually().untilAsserted(() -> {
            Timer target = latency(targetRegistry());
            assertThat(target.takeSnapshot().percentileValues())
                    .extracting(ValueAtPercentile::percentile)
                    .containsExactly(0.5, 0.99);
            assertThat(target.takeSnapshot().histogramCounts())
                    .extracting(CountAtBucket::bucket)
                    .containsExactly(1e8);
            Timer targetPlain = targetRegistry().get("orders.plain").timer();
            assertThat(targetPlain.count()).isEqualTo(1);
            assertThat(targetPlain.takeSnapshot().percentileValues()).isEmpty();
        });
    }

    @Test
    void a_meter_removed_by_the_producer_is_removed_from_the_target_registry() {
        MicrometrosMeterRegistry producer = producer("orders");
        consume();
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));

        producer.remove(latency);

        eventually().untilAsserted(
                () -> assertThat(targetRegistry().find("orders.latency").timer()).isNull());
    }

    @Test
    void a_meter_registered_again_after_its_removal_starts_from_zero() {
        MicrometrosMeterRegistry producer = producer("orders");
        consume();
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        producer.remove(latency);
        eventually().untilAsserted(
                () -> assertThat(targetRegistry().find("orders.latency").timer()).isNull());

        producer.timer("orders.latency").record(Duration.ofMillis(20));

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(latency(targetRegistry()).totalTime(TimeUnit.MILLISECONDS)).isEqualTo(20);
        });
    }

    @Test
    void a_meter_removed_and_registered_again_before_a_pass_starts_from_zero() {
        MicrometrosMeterRegistry producer = producer("orders");
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        producer.remove(latency);
        producer.timer("orders.latency").record(Duration.ofMillis(20));

        consume();

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(latency(targetRegistry()).totalTime(TimeUnit.MILLISECONDS)).isEqualTo(20);
        });
    }

    @Test
    void a_timer_registered_again_with_other_percentiles_has_these_only() {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.remove(Timer.builder("orders.latency").publishPercentiles(0.5).register(producer));
        Timer.builder("orders.latency").publishPercentiles(0.99).register(producer).record(Duration.ofMillis(20));

        consume();

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).takeSnapshot().percentileValues())
                .extracting(ValueAtPercentile::percentile)
                .containsExactly(0.99));
    }

    @Test
    void a_consumer_started_again_gives_a_counter_registered_again_what_it_counted_since() {
        MicrometrosMeterRegistry producer = producer("orders");
        Counter first = producer.counter("orders.placed");
        first.increment(1000);
        producer.remove(first);
        producer.counter("orders.placed").increment(5);

        consume();

        eventually().untilAsserted(
                () -> assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(5));
    }

    @Test
    void a_meter_registered_again_as_another_type_is_exported() {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.remove(producer.counter("orders.latency"));
        producer.timer("orders.latency").record(Duration.ofMillis(20));

        consume();

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        assertThat(errors()).isEmpty();
    }

    @Test
    void what_was_recorded_before_the_consumer_started_is_not_given_the_time_it_started() {
        long recordingTime = clock.wallTime();
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));
        clock.add(Duration.ofSeconds(50));
        AtomicLong registrationTime = new AtomicLong();

        consume(ConsumerSettings.builder(), (identity, sampleClock) -> {
            MeterRegistry registry = targetRegistry(identity, sampleClock);
            registry.config().onMeterAdded(meter -> registrationTime.set(sampleClock.wallTime()));
            return registry;
        });

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        assertThat(registrationTime).hasValue(recordingTime);
        eventually().until(() -> targetRegistry().config().clock().wallTime() == clock.wallTime());
    }

    @Test
    void a_counter_increments_its_target_by_what_it_gained() {
        MicrometrosMeterRegistry producer = producer("orders");
        Counter placed = producer.counter("orders.placed");
        placed.increment(2);
        consume();
        eventually().untilAsserted(
                () -> assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(2));

        placed.increment(5);

        eventually().untilAsserted(
                () -> assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(7));
    }

    @Test
    void a_sample_older_than_the_maximum_age_is_expired() {
        MicrometrosMeterRegistry producer = producer("orders");
        Timer latency = producer.timer("orders.latency");
        latency.record(Duration.ofMillis(10));
        clock.add(Duration.ofSeconds(2));
        latency.record(Duration.ofMillis(20));

        consume(ConsumerSettings.builder().maxSampleAge(Duration.ofSeconds(1)));

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).totalTime(TimeUnit.MILLISECONDS)).isEqualTo(20);
            assertThat(healthRegistry.get("micrometros.consumer.samples.expired").functionCounter().count())
                    .isEqualTo(1);
        });
    }

    @Test
    void samples_overwritten_in_a_full_ring_are_counted_as_lost() {
        MicrometrosMeterRegistry producer = producer("orders");
        Timer latency = producer.timer("orders.latency");
        for (int sample = 0; sample < 10; sample++) {
            latency.record(Duration.ofMillis(10));
        }

        consume();

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(3);
            assertThat(healthRegistry.get("micrometros.consumer.samples.lost")
                            .tag("application", "orders")
                            .tag("instance", "orders-1")
                            .functionCounter()
                            .count())
                    .isEqualTo(7);
        });
    }

    @Test
    void samples_a_producer_dropped_from_a_full_ring_are_counted_as_dropped() {
        MicrometrosMeterRegistry producer = producer("orders", FullRingPolicy.DROP_NEWEST);
        Timer latency = producer.timer("orders.latency");
        for (int sample = 0; sample < 6; sample++) {
            latency.record(Duration.ofMillis(10));
        }

        consume();

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(4);
            assertThat(healthRegistry.get("micrometros.consumer.samples.dropped").functionCounter().count())
                    .isEqualTo(2);
            assertThat(healthRegistry.get("micrometros.consumer.samples.lost").functionCounter().count())
                    .isZero();
        });
    }

    @Test
    void the_consumer_reports_its_sessions_its_lag_and_its_busy_time() {
        producer("orders");

        consume();

        eventually().untilAsserted(() -> {
            assertThat(healthRegistry.get("micrometros.consumer.sessions").gauge().value()).isEqualTo(1);
            assertThat(healthRegistry.get("micrometros.consumer.lag").gauge().value()).isZero();
            assertThat(healthRegistry.get("micrometros.consumer.reader.busy").functionCounter().count())
                    .isPositive();
        });
    }

    /**
     * As a container and the one that replaces it, under one host name and each with the process id 1.
     */
    @Test
    void two_producers_with_the_same_names_each_report_their_losses() {
        MicrometrosMeterRegistry replaced = producer("orders");
        consume();
        eventually().until(() -> lagGauges() == 1);
        Timer latency = producer("orders", FullRingPolicy.DROP_NEWEST).timer("orders.latency");
        eventually().until(() -> lagGauges() == 2);

        replaced.close();

        eventually().until(() -> lagGauges() == 1);
        eventually().until(() -> {
            for (int sample = 0; sample < 1000; sample++) {
                latency.record(Duration.ofMillis(10));
            }
            return healthRegistry.get("micrometros.consumer.samples.dropped").functionCounter().count() > 0;
        });
    }

    @Test
    void each_producer_has_its_own_target_registry() {
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));
        producer("billing").timer("orders.latency").record(Duration.ofMillis(20));

        consume();

        eventually().untilAsserted(() -> {
            assertThat(identities).extracting(ProducerIdentity::applicationName)
                    .containsExactlyInAnyOrder("orders", "billing");
            assertThat(targetRegistries).extracting(registry -> latency(registry).count())
                    .containsExactly(1L, 1L);
        });
    }

    @Test
    void a_directory_that_cannot_be_consumed_is_logged_once_and_the_others_are_consumed() throws IOException {
        Path broken = Files.createDirectory(rootDirectory.resolve("broken"));
        Files.write(broken.resolve("session"), sessionOfAnotherKind());
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));

        consume();

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        await().pollDelay(Duration.ofMillis(100)).atMost(WAIT).untilAsserted(() -> assertThat(errors())
                .extracting(LoggingEvent::getFormattedMessage)
                .containsExactly("Micrometros cannot consume " + broken));
    }

    @Test
    void a_session_that_cannot_be_opened_for_now_is_logged_once_and_consumed_later() throws IOException {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        Path rings = sessionDirectory(producer).resolve("rings");
        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(rings);
        Files.setPosixFilePermissions(rings, Set.of());

        consume();
        await().pollDelay(Duration.ofMillis(100)).atMost(WAIT).untilAsserted(() -> assertThat(errors())
                .extracting(LoggingEvent::getFormattedMessage)
                .containsExactly("Micrometros cannot open " + onlySession() + " for now, and tries again"));
        Files.setPosixFilePermissions(rings, permissions);

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
    }

    @Test
    void a_factory_that_fails_to_read_a_file_is_not_called_again() {
        producer("orders");
        AtomicInteger calls = new AtomicInteger();

        consume(ConsumerSettings.builder(), (identity, sampleClock) -> {
            calls.incrementAndGet();
            throw new UncheckedIOException(new IOException("No certificate"));
        });

        eventually().untilAsserted(() -> assertThat(errors()).hasSize(1));
        await().during(Duration.ofMillis(100)).atMost(WAIT).until(() -> calls.get() == 1);
    }

    @Test
    void a_session_that_cannot_be_read_for_now_is_read_again_later() throws IOException {
        MicrometrosMeterRegistry producer = producer("orders");
        for (int counter = 0; counter < 3; counter++) {
            producer.counter(counter + "n".repeat(100_000));
        }
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        Path nextCatalogFile = sessionDirectory(producer).resolve("catalog-1");
        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(nextCatalogFile);
        Files.setPosixFilePermissions(nextCatalogFile, Set.of());

        consume();
        await().pollDelay(Duration.ofMillis(100)).atMost(WAIT).untilAsserted(() -> assertThat(warnings())
                .singleElement().asString().startsWith("Micrometros cannot read all of " + onlySession()));
        Files.setPosixFilePermissions(nextCatalogFile, permissions);

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        assertThat(errors()).isEmpty();
    }

    @Test
    void a_producer_whose_registry_cannot_be_built_does_not_stop_the_others() {
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));
        producer("billing").timer("orders.latency").record(Duration.ofMillis(20));

        consume(ConsumerSettings.builder(), (identity, sampleClock) -> {
            if (identity.applicationName().equals("billing")) {
                throw new IllegalStateException("No exporter for billing");
            }
            return targetRegistry(identity, sampleClock);
        });

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(errors()).hasSize(1);
        });
    }

    @Test
    void a_producer_whose_exporter_lacks_a_class_does_not_stop_the_others() {
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));
        producer("billing");
        consume(ConsumerSettings.builder(), (identity, sampleClock) -> {
            if (identity.applicationName().equals("billing")) {
                throw new NoClassDefFoundError("com/acme/Client");
            }
            return targetRegistry(identity, sampleClock);
        });

        eventually().untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(errors()).extracting(LoggingEvent::getFormattedMessage)
                    .singleElement().asString().startsWith("Micrometros cannot consume");
        });
        assertThat(consumer.isRunning()).isTrue();
    }

    @Test
    void it_runs_until_closed() {
        producer("orders");
        consume();
        assertThat(consumer.isRunning()).isTrue();
        eventually().until(() -> consumer.sessionCount() == 1);

        consumer.close();

        assertThat(consumer.isRunning()).isFalse();
        assertThat(consumer.sessionCount()).isZero();
    }

    /**
     * The reader thread, or a recorder thread when there are some.
     */
    @Test
    void it_does_not_run_once_a_thread_failed() {
        failAThread(ConsumerSettings.builder());

        eventually().untilAsserted(() -> {
            assertThat(consumer.isRunning()).isFalse();
            assertThat(errors()).extracting(LoggingEvent::getFormattedMessage)
                    .anyMatch(message -> message.endsWith("thread failed"));
        });
    }

    @Test
    void it_closes_even_when_a_failed_thread_leaves_its_dispatch_ring_full() {
        failAThread(ConsumerSettings.builder().dispatchRingCapacity(64));
        eventually().until(() -> !consumer.isRunning());
        LockSupport.parkNanos(Duration.ofSeconds(1).toNanos());
        MicrometrosConsumer failed = consumer;
        consumer = null;

        assertTimeoutPreemptively(WAIT, failed::close);
    }

    @Test
    void another_consumer_of_the_same_jvm_takes_over_from_one_that_failed() {
        failAThread(ConsumerSettings.builder().dispatchRingCapacity(64));
        eventually().until(() -> !consumer.isRunning());

        try (MicrometrosConsumer failed = consumer) {
            consume();

            eventually().untilAsserted(
                    () -> assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(1));
        }
    }

    @Test
    void closing_the_consumer_closes_the_target_registries() {
        producer("orders");
        consume();
        eventually().until(() -> !targetRegistries.isEmpty());

        consumer.close();

        assertThat(targetRegistry().isClosed()).isTrue();
        assertThat(healthRegistry.find("micrometros.consumer.lag").gauge()).isNull();
    }

    @Test
    void closing_the_consumer_right_after_a_producer_exports_its_last_samples() {
        MicrometrosMeterRegistry producer = producer("orders");
        consumeOnce();
        eventually().until(() -> !targetRegistries.isEmpty());

        producer.timer("orders.latency").record(Duration.ofMillis(10));
        producer.counter("orders.placed").increment();
        producer.close();
        consumer.close();

        assertThat(latency(targetRegistry()).count()).isEqualTo(1);
        assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(1);
        assertThat(rootDirectory).isEmptyDirectory();
    }

    @Test
    void closing_the_consumer_exports_a_producer_not_discovered_yet() {
        consumeOnce();
        eventually().until(() ->
                healthRegistry.get("micrometros.consumer.reader.busy").functionCounter().count() > 0);

        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        producer.counter("orders.placed").increment();
        producer.close();
        consumer.close();

        assertThat(latency(targetRegistry()).count()).isEqualTo(1);
        assertThat(targetRegistry().get("orders.placed").counter().count()).isEqualTo(1);
        assertThat(rootDirectory).isEmptyDirectory();
    }

    @Test
    void closing_the_consumer_exports_a_running_producer_and_leaves_its_session() {
        MicrometrosMeterRegistry producer = producer("orders");
        consumeOnce();
        eventually().until(() -> !targetRegistries.isEmpty());

        producer.timer("orders.latency").record(Duration.ofMillis(10));
        consumer.close();

        assertThat(latency(targetRegistry()).count()).isEqualTo(1);
        assertThat(sessionDirectory(producer)).exists();
    }

    @Test
    void a_registry_slow_to_close_does_not_keep_the_other_producers_from_being_read() {
        MicrometrosMeterRegistry orders = producer("orders");
        MicrometrosMeterRegistry billing = producer("billing");
        CountDownLatch closing = new CountDownLatch(1);
        CountDownLatch backendAnswers = new CountDownLatch(1);
        consume(ConsumerSettings.builder(), (identity, sampleClock) ->
                identity.applicationName().equals("billing")
                        ? registryClosing(sampleClock, () -> {
                            closing.countDown();
                            awaitLatch(backendAnswers);
                        })
                        : targetRegistry(identity, sampleClock));

        billing.close();
        eventually().until(() -> closing.getCount() == 0);
        orders.timer("orders.latency").record(Duration.ofMillis(10));

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        assertThat(SessionDirectories.list(rootDirectory)).hasSize(2);
        assertThat(healthRegistry.find("micrometros.consumer.lag").tag("application", "billing").gauge()).isNull();

        backendAnswers.countDown();
        eventually().untilAsserted(() -> assertThat(SessionDirectories.list(rootDirectory)).hasSize(1));
    }

    @Test
    void closing_the_consumer_waits_for_the_registries_to_close() {
        producer("orders");
        AtomicBoolean created = new AtomicBoolean();
        AtomicBoolean closed = new AtomicBoolean();
        consume(ConsumerSettings.builder(), (identity, sampleClock) -> {
            created.set(true);
            return registryClosing(sampleClock, () -> {
                LockSupport.parkNanos(Duration.ofMillis(300).toNanos());
                closed.set(true);
            });
        });
        eventually().untilTrue(created);

        consumer.close();

        assertThat(closed).isTrue();
    }

    @Test
    void a_registry_that_fails_to_close_is_logged_and_its_session_still_deleted() {
        MicrometrosMeterRegistry orders = producer("orders");
        producer("billing").timer("orders.latency").record(Duration.ofMillis(10));
        Path session = SessionDirectories.list(rootDirectory).stream()
                .filter(directory -> directory.getFileName().toString().startsWith("orders"))
                .findFirst().orElseThrow();
        consume(ConsumerSettings.builder(), (identity, sampleClock) ->
                identity.applicationName().equals("orders")
                        ? registryClosing(sampleClock, () -> {
                            throw new IllegalStateException("The backend is gone");
                        })
                        : targetRegistry(identity, sampleClock));
        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));

        orders.close();

        eventually().untilAsserted(() -> {
            assertThat(session).doesNotExist();
            assertThat(TestLoggerFactory.getAllLoggingEvents())
                    .extracting(LoggingEvent::getLevel, LoggingEvent::getFormattedMessage)
                    .contains(tuple(Level.WARN, "Micrometros cannot close " + session + " properly"));
        });
    }

    @Test
    void a_session_that_fails_while_read_is_retired_and_its_registry_closed() throws IOException {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        consume();
        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));

        corruptNextCatalogEvent();

        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().isClosed()).isTrue();
            assertThat(healthRegistry.get("micrometros.consumer.sessions").gauge().value()).isZero();
            assertThat(errors()).extracting(LoggingEvent::getFormattedMessage)
                    .anyMatch(message -> message.startsWith("Micrometros stops consuming"));
        });
    }

    @Test
    void a_producer_that_closes_is_consumed_to_its_end_then_its_session_deleted() {
        MicrometrosMeterRegistry producer = producer("orders");
        Path session = sessionDirectory(producer);
        consume();
        eventually().until(() -> !targetRegistries.isEmpty());

        producer.timer("orders.latency").record(Duration.ofMillis(10));
        producer.close();

        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().isClosed()).isTrue();
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(rootDirectory).isEmptyDirectory();
            assertThat(healthRegistry.get("micrometros.consumer.sessions").gauge().value()).isZero();
            assertThat(TestLoggerFactory.getAllLoggingEvents())
                    .extracting(LoggingEvent::getLevel, LoggingEvent::getFormattedMessage)
                    .contains(tuple(Level.INFO,
                            "Micrometros consumed " + session + " to its end: its producer closed"));
        });
    }

    @Test
    void a_producer_that_dies_is_consumed_to_its_end_then_its_session_deleted() throws Exception {
        Process producer = ProducerProcess.start(rootDirectory);
        Path session = onlySession();
        producer.destroyForcibly().waitFor();

        consume();

        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().isClosed()).isTrue();
            assertThat(latency(targetRegistry()).count()).isEqualTo(ProducerProcess.LATENCIES);
            assertThat(rootDirectory).isEmptyDirectory();
            assertThat(TestLoggerFactory.getAllLoggingEvents())
                    .extracting(LoggingEvent::getLevel, LoggingEvent::getFormattedMessage)
                    .contains(tuple(Level.WARN,
                            "Micrometros consumed " + session + " to its end: its producer stopped without closing"));
        });
    }

    @Test
    void a_session_whose_files_are_deleted_is_consumed_no_more() throws IOException {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        Path session = sessionDirectory(producer);
        consume();
        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));

        SessionDirectories.delete(session);

        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().isClosed()).isTrue();
            assertThat(errors()).extracting(LoggingEvent::getFormattedMessage)
                    .singleElement().asString()
                    .startsWith("Micrometros stops consuming " + session + ": its files were deleted");
        });
    }

    @Test
    void a_session_another_consumer_holds_is_left_to_it() throws InterruptedException {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        SessionLock otherConsumer = SessionLock.tryAcquireOrCreate(
                sessionDirectory(producer).resolve(SessionDirectories.CONSUMER_LOCK)).orElseThrow();

        consume();
        Thread.sleep(100);
        assertThat(targetRegistries).isEmpty();
        otherConsumer.close();

        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
    }

    @Test
    void a_consumer_started_again_goes_on_from_where_the_last_one_stopped() {
        MicrometrosMeterRegistry producer = producer("orders");
        producer.timer("orders.latency").record(Duration.ofMillis(10));
        producer.counter("orders.placed").increment();
        consume();
        eventually().untilAsserted(() -> assertThat(latency(targetRegistry()).count()).isEqualTo(1));
        consumer.close();

        producer.timer("orders.latency").record(Duration.ofMillis(20));
        producer.timer("orders.latency").record(Duration.ofMillis(30));
        producer.counter("orders.placed").increment(2);
        consume();

        eventually().untilAsserted(() -> {
            assertThat(targetRegistries).hasSize(2);
            MeterRegistry restarted = targetRegistries.get(1);
            assertThat(latency(restarted).count()).isEqualTo(2);
            assertThat(latency(restarted).max(TimeUnit.MILLISECONDS)).isEqualTo(30);
            assertThat(restarted.get("orders.placed").counter().count()).isEqualTo(3);
        });
    }

    @Test
    void a_session_whose_producer_died_while_creating_it_is_deleted() throws IOException {
        Path session = Files.createDirectory(rootDirectory.resolve("orders-orders-1-1-1"));
        Files.createFile(session.resolve(SessionDirectories.PRODUCER_LOCK));
        Files.createFile(session.resolve("rings"));

        consume();

        eventually().untilAsserted(() -> {
            assertThat(rootDirectory).isEmptyDirectory();
            assertThat(TestLoggerFactory.getAllLoggingEvents()).extracting(LoggingEvent::getFormattedMessage)
                    .contains("Micrometros deleted " + session + ": its producer died while creating it");
        });
        assertThat(targetRegistries).isEmpty();
    }

    @Test
    void a_duration_that_is_not_positive_is_refused() {
        ConsumerSettings settings = ConsumerSettings.builder().maxSampleAge(Duration.ZERO).build();

        assertThatThrownBy(() -> new MicrometrosConsumer(settings, this::targetRegistry, healthRegistry))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("maxSampleAge must be positive, not PT0S");
    }

    MicrometrosMeterRegistry producer(String applicationName) {
        return producer(applicationName, FullRingPolicy.OVERWRITE_OLDEST);
    }

    private MicrometrosMeterRegistry producer(String applicationName, FullRingPolicy fullRingPolicy) {
        return producer(applicationName, fullRingPolicy, 4);
    }

    MicrometrosMeterRegistry producer(String applicationName, FullRingPolicy fullRingPolicy, int ringCapacity) {
        MicrometrosMeterRegistry producer = new MicrometrosMeterRegistry(
                MicrometrosSettings.builder()
                        .applicationName(applicationName)
                        .instanceName(applicationName + "-1")
                        .attribute("service.version", "1.4.2")
                        .rootDirectory(rootDirectory)
                        .rings(8)
                        .ringCapacity(ringCapacity)
                        .fullRingPolicy(fullRingPolicy)
                        .build(),
                clock);
        producers.add(producer);
        return producer;
    }

    /**
     * The reader thread, alone, by default.
     */
    int recorders() {
        return 1;
    }

    void consume() {
        consume(ConsumerSettings.builder());
    }

    private void consume(ConsumerSettings.ConsumerSettingsBuilder settings) {
        consume(settings, this::targetRegistry);
    }

    private void consume(ConsumerSettings.ConsumerSettingsBuilder settings, RegistryFactory registryFactory) {
        consumer = new MicrometrosConsumer(
                settings.rootDirectory(rootDirectory)
                        .recorders(recorders())
                        .sessionDiscoveryInterval(Duration.ofMillis(10))
                        .build(),
                registryFactory,
                healthRegistry,
                clock);
        consumer.start();
    }

    /**
     * Its threads do one pass, then wait until it is closed.
     */
    private void consumeOnce() {
        consume(ConsumerSettings.builder().idleStrategy(() -> new FixedIdleStrategy(Duration.ofHours(1))));
    }

    private void failAThread(ConsumerSettings.ConsumerSettingsBuilder settings) {
        producer("orders").counter("orders.placed").increment();
        consume(settings, (identity, sampleClock) -> new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock) {
            @Override
            protected Counter newCounter(Meter.Id id) {
                throw new OutOfMemoryError("Simulated");
            }
        });
    }

    private MeterRegistry targetRegistry(ProducerIdentity identity, Clock sampleClock) {
        SimpleMeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock);
        identities.add(identity);
        targetRegistries.add(registry);
        return registry;
    }

    private static MeterRegistry registryClosing(Clock sampleClock, Runnable close) {
        return new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock) {
            @Override
            public void close() {
                close.run();
                super.close();
            }
        };
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            latch.await(WAIT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The target registry is there before its meters.
     */
    static ConditionFactory eventually() {
        return await().atMost(WAIT).ignoreExceptionsInstanceOf(MeterNotFoundException.class);
    }

    MeterRegistry targetRegistry() {
        assertThat(targetRegistries).hasSize(1);
        return targetRegistries.get(0);
    }

    SimpleMeterRegistry healthRegistry() {
        return healthRegistry;
    }

    private int lagGauges() {
        return healthRegistry.find("micrometros.consumer.lag").gauges().size();
    }

    private Path sessionDirectory(MicrometrosMeterRegistry producer) {
        assertThat(producers).containsExactly(producer);
        return onlySession();
    }

    private Path onlySession() {
        List<Path> sessions = SessionDirectories.list(rootDirectory);
        assertThat(sessions).hasSize(1);
        return sessions.get(0);
    }

    static Timer latency(MeterRegistry registry) {
        return registry.get("orders.latency").timer();
    }

    private static List<LoggingEvent> errors() {
        return logged(Level.ERROR);
    }

    private static List<String> warnings() {
        return logged(Level.WARN).stream().map(LoggingEvent::getFormattedMessage).collect(Collectors.toList());
    }

    private static List<LoggingEvent> logged(Level level) {
        return TestLoggerFactory.getAllLoggingEvents().stream()
                .filter(event -> event.getLevel() == level)
                .collect(Collectors.toList());
    }

    private void corruptNextCatalogEvent() throws IOException {
        ByteBuffer catalog = new MappedFileMemoryProvider(onlySession()).open("catalog-0");
        int eventOffset = FileHeader.SIZE;
        while (catalog.getInt(eventOffset) != 0) {
            eventOffset += catalog.getInt(eventOffset);
        }
        catalog.putInt(eventOffset, -8);
    }

    private static byte[] sessionOfAnotherKind() {
        ByteBuffer session = ByteBuffer.allocate(256).order(ByteOrder.nativeOrder());
        session.putInt(0, 0x4D4D5453).putInt(4, 1).putInt(8, 1).putInt(64, 1);
        return session.array();
    }
}
