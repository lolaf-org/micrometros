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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.search.MeterNotFoundException;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;
import org.slf4j.event.Level;

/**
 * The gauges and the function meters, from the producer to the target registry.
 */
class PolledMetersTest {

    private static final Duration WAIT = Duration.ofSeconds(10);

    private static final Duration SOON = Duration.ofMillis(5);

    @TempDir
    Path rootDirectory;

    private List<MeterRegistry> targetRegistries;

    private MicrometrosMeterRegistry producer;

    private MicrometrosConsumer consumer;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
        targetRegistries = new CopyOnWriteArrayList<>();
        producer = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .rootDirectory(rootDirectory)
                .pollingInterval(SOON)
                .build());
    }

    @AfterEach
    void tearDown() {
        consumer.close();
        producer.close();
        TestLoggerFactory.clearAll();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_gauge_follows_its_value(int recorders) {
        consume(recorders);
        AtomicInteger openOrders = new AtomicInteger(3);
        Gauge.builder("orders.open", openOrders, AtomicInteger::get)
                .description("The orders not filled yet")
                .baseUnit("orders")
                .tag("side", "buy")
                .register(producer);
        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(3));

        openOrders.set(8);

        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(8));
        Meter.Id id = openOrders().getId();
        assertThat(id.getDescription()).isEqualTo("The orders not filled yet");
        assertThat(id.getBaseUnit()).isEqualTo("orders");
        assertThat(id.getTag("side")).isEqualTo("buy");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_time_gauge_has_the_unit_of_the_target_registry(int recorders) {
        consume(recorders);
        TimeGauge.builder("uptime", () -> 1_500, TimeUnit.MILLISECONDS).register(producer);

        eventually().untilAsserted(() -> {
            TimeGauge uptime = targetRegistry().get("uptime").timeGauge();
            assertThat(uptime.value()).isCloseTo(1.5, within(1e-9));
            assertThat(uptime.getId().getBaseUnit()).isEqualTo("seconds");
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_function_counter_and_a_function_timer_export_their_totals(int recorders) {
        consume(recorders);
        AtomicLong calls = new AtomicLong(7);
        FunctionCounter.builder("cache.evictions", calls, AtomicLong::get).baseUnit("entries").register(producer);
        FunctionTimer.builder("cache.loads", calls, AtomicLong::get, AtomicLong::get, TimeUnit.SECONDS)
                .register(producer);

        eventually().untilAsserted(() -> {
            FunctionCounter evictions = targetRegistry().get("cache.evictions").functionCounter();
            assertThat(evictions.count()).isEqualTo(7);
            assertThat(evictions.getId().getBaseUnit()).isEqualTo("entries");
            FunctionTimer loads = targetRegistry().get("cache.loads").functionTimer();
            assertThat(loads.count()).isEqualTo(7);
            assertThat(loads.totalTime(TimeUnit.SECONDS)).isEqualTo(7);
        });
    }

    /**
     * The count of the function timer is the active tasks.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_long_task_timer_exports_its_active_tasks_until_it_is_removed(int recorders) {
        consume(recorders);
        LongTaskTimer batch = LongTaskTimer.builder("batch").tag("kind", "nightly").register(producer);
        LongTaskTimer.Sample task = batch.start();

        eventually().untilAsserted(() -> {
            FunctionTimer active = targetRegistry().get("batch").tag("kind", "nightly").functionTimer();
            assertThat(active.count()).isEqualTo(1);
            assertThat(active.totalTime(TimeUnit.SECONDS)).isPositive();
            assertThat(targetRegistry().get("batch.max").tag("kind", "nightly").timeGauge().value()).isPositive();
        });
        task.stop();
        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().get("batch").functionTimer().count()).isZero();
            assertThat(targetRegistry().get("batch").functionTimer().totalTime(TimeUnit.SECONDS)).isZero();
            assertThat(targetRegistry().get("batch.max").timeGauge().value()).isZero();
        });

        producer.remove(batch);

        eventually().untilAsserted(() -> assertThat(targetRegistry().getMeters()).isEmpty());
    }

    /**
     * Micrometer holds weakly the object a meter reads.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void the_meters_still_read_their_values_after_a_garbage_collection(int recorders) {
        consume(recorders);
        AtomicLong calls = new AtomicLong(1);
        Gauge.builder("gauge", calls, AtomicLong::get).register(producer);
        TimeGauge.builder("time.gauge", calls, TimeUnit.SECONDS, AtomicLong::get).register(producer);
        FunctionCounter.builder("function.counter", calls, AtomicLong::get).register(producer);
        FunctionTimer.builder("function.timer", calls, AtomicLong::get, AtomicLong::get, TimeUnit.SECONDS)
                .register(producer);
        LongTaskTimer tasks = LongTaskTimer.builder("long.task.timer").register(producer);
        eventually().untilAsserted(() -> assertThat(targetRegistry().getMeters()).hasSize(6));

        System.gc();
        calls.set(2);
        tasks.start();

        eventually().untilAsserted(() -> {
            assertThat(targetRegistry().get("gauge").gauge().value()).isEqualTo(2);
            assertThat(targetRegistry().get("time.gauge").timeGauge().value()).isEqualTo(2);
            assertThat(targetRegistry().get("function.counter").functionCounter().count()).isEqualTo(2);
            assertThat(targetRegistry().get("function.timer").functionTimer().count()).isEqualTo(2);
            assertThat(targetRegistry().get("function.timer").functionTimer().totalTime(TimeUnit.SECONDS))
                    .isEqualTo(2);
            assertThat(targetRegistry().get("long.task.timer").functionTimer().count()).isEqualTo(1);
            assertThat(targetRegistry().get("long.task.timer.max").timeGauge().value()).isPositive();
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_gauge_removed_is_not_exported_anymore(int recorders) {
        consume(recorders);
        Gauge gauge = Gauge.builder("orders.open", () -> 3).register(producer);
        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(3));

        producer.remove(gauge);

        eventually().untilAsserted(() -> assertThat(targetRegistry().getMeters()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_gauge_removed_and_registered_again_before_a_pass_exports_its_new_value(int recorders) {
        Gauge first = gaugeInTheCatalog(3);
        producer.remove(first);
        gaugeInTheCatalog(8);

        consume(recorders);

        eventually().untilAsserted(() -> {
            assertThat(openOrders().value()).isEqualTo(8);
            assertThat(targetRegistry().getMeters()).hasSize(1);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_gauge_registered_again_while_the_poller_is_in_a_pass_exports_its_new_value(int recorders)
            throws InterruptedException {
        consume(recorders);
        Gauge first = gaugeInTheCatalog(3);
        AtomicBoolean slow = new AtomicBoolean();
        CountDownLatch inAPass = new CountDownLatch(1);
        CountDownLatch registeredAgain = new CountDownLatch(1);
        Gauge.builder("slow", () -> {
            if (slow.get()) {
                inAPass.countDown();
                awaitQuietly(registeredAgain);
            }
            return 1;
        }).register(producer);
        Gauge.builder("after.slow", () -> 1).register(producer);
        eventually().untilAsserted(() -> assertThat(targetRegistry().getMeters()).hasSize(3));
        slow.set(true);
        assertThat(inAPass.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        producer.remove(first);
        Gauge.builder("orders.open", () -> 8).register(producer);
        registeredAgain.countDown();

        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(8));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_gauge_replaced_by_a_counter_of_the_same_name_exports_the_counter(int recorders) {
        consume(recorders);
        Gauge gauge = gaugeInTheCatalog(3);
        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(3));

        producer.remove(gauge);
        producer.counter("orders.open").increment(5);

        eventually().untilAsserted(
                () -> assertThat(targetRegistry().get("orders.open").counter().count()).isEqualTo(5));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void a_producer_that_closes_exports_its_last_values(int recorders) {
        consume(recorders);
        AtomicInteger openOrders = new AtomicInteger(3);
        Gauge.builder("orders.open", openOrders, AtomicInteger::get).register(producer);
        eventually().untilAsserted(() -> assertThat(openOrders().value()).isEqualTo(3));

        openOrders.set(0);
        producer.close();

        eventually().until(() -> targetRegistry().isClosed());
        assertThat(openOrders().value()).isZero();
        assertThat(rootDirectory).isEmptyDirectory();
        assertThat(TestLoggerFactory.getAllLoggingEvents())
                .filteredOn(event -> event.getLevel() == Level.ERROR)
                .extracting(LoggingEvent::getFormattedMessage)
                .isEmpty();
    }

    /**
     * Returns once the gauge is read a second time: it enters the catalog after the first.
     */
    private Gauge gaugeInTheCatalog(double value) {
        AtomicInteger reads = new AtomicInteger();
        Gauge gauge = Gauge.builder("orders.open", () -> {
            reads.incrementAndGet();
            return value;
        }).register(producer);
        eventually().until(() -> reads.get() >= 2);
        return gauge;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Gauge openOrders() {
        return targetRegistry().get("orders.open").gauge();
    }

    private void consume(int recorders) {
        consumer = new MicrometrosConsumer(
                ConsumerSettings.builder()
                        .rootDirectory(rootDirectory)
                        .recorders(recorders)
                        .sessionDiscoveryInterval(Duration.ofMillis(10))
                        .build(),
                this::targetRegistry,
                new SimpleMeterRegistry());
        consumer.start();
    }

    private MeterRegistry targetRegistry(ProducerIdentity identity, Clock sampleClock) {
        MeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock);
        targetRegistries.add(registry);
        return registry;
    }

    /**
     * The target registry is there before its meters.
     */
    private static ConditionFactory eventually() {
        return await().atMost(WAIT).ignoreExceptionsInstanceOf(MeterNotFoundException.class);
    }

    private MeterRegistry targetRegistry() {
        assertThat(targetRegistries).hasSize(1);
        return targetRegistries.get(0);
    }
}
