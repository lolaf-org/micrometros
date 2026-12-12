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
package org.lolaf.micrometros.consumer.meter;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.micrometer.registry.otlp.OtlpConfig;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.catalog.MeterType;
import org.lolaf.micrometros.core.counter.CounterRowsReader;
import org.lolaf.micrometros.core.memory.DirectMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.polled.PolledRows;
import org.lolaf.micrometros.core.polled.PolledRowsReader;

/**
 * A long task timer is exported as Micrometer exports its own.
 */
class TargetLongTaskTimerTest {

    private MockClock clock;

    @BeforeEach
    void setUp() {
        clock = new MockClock();
    }

    @Test
    void prometheus_gets_what_micrometer_s_own_gives_it() {
        PrometheusMeterRegistry own = prometheus();
        PrometheusMeterRegistry target = prometheus();

        recordTwoTasks(own, target);

        assertThat(target.scrape()).isEqualTo(own.scrape()).contains(
                "my_task_seconds_count{kind=\"nightly\"} 2",
                "my_task_seconds_sum{kind=\"nightly\"} 7.0",
                "my_task_seconds_max{kind=\"nightly\"} 5.0");
    }

    @Test
    void otlp_gets_what_micrometer_s_own_gives_it() {
        List<String> sentByOwn = new ArrayList<>();
        List<String> sentByTarget = new ArrayList<>();
        MeterRegistry own = otlp(sentByOwn);
        MeterRegistry target = otlp(sentByTarget);

        recordTwoTasks(own, target);
        own.close();
        target.close();

        assertThat(sentByTarget).hasSize(2);
        String first = metrics(sentByTarget.get(0));
        String second = metrics(sentByTarget.get(1));
        assertThat(sentByOwn).singleElement()
                .satisfies(request -> assertThat(metrics(request)).isIn(first + second, second + first));
    }

    /**
     * One started five seconds ago, the other two.
     */
    private void recordTwoTasks(MeterRegistry own, MeterRegistry target) {
        LongTaskTimer timer = LongTaskTimer.builder("my.task")
                .description("The tasks under way")
                .tag("kind", "nightly")
                .register(own);
        PolledRow row = register(target);
        timer.start();
        clock.add(3, TimeUnit.SECONDS);
        timer.start();
        clock.add(2, TimeUnit.SECONDS);
        row.set(PolledRow.COUNT, timer.activeTasks());
        row.set(PolledRow.TOTAL_NANOS, timer.duration(TimeUnit.NANOSECONDS));
        row.set(PolledRow.MAX_NANOS, timer.max(TimeUnit.NANOSECONDS));
    }

    private static PolledRow register(MeterRegistry target) {
        MemoryProvider memory = new DirectMemoryProvider();
        PolledRow row = new PolledRows(memory).allocate();
        new TargetMeters(target, new CounterRowsReader(memory, 1), new PolledRowsReader(memory))
                .register(MeterDefinition.builder()
                        .type(MeterType.LONG_TASK_TIMER)
                        .name("my.task")
                        .description("The tasks under way")
                        .tag("kind", "nightly")
                        .polledRowIndex(row.index())
                        .build());
        return row;
    }

    private PrometheusMeterRegistry prometheus() {
        return new PrometheusMeterRegistry(PrometheusConfig.DEFAULT, new PrometheusRegistry(), clock);
    }

    /**
     * It sends when it closes, each meter in a request of its own: both metrics at once for Micrometer's own timer.
     */
    private MeterRegistry otlp(List<String> sent) {
        OtlpConfig config = key -> key.equals("otlp.batchSize") ? "1" : null;
        return OtlpMeterRegistry.builder(config)
                .clock(clock)
                .metricsSender(request -> sent.add(new String(request.getMetricsData(), ISO_8859_1)))
                .build();
    }

    /**
     * @return what follows the resource: the metrics, each from its field number and its length, four bytes before
     *         its name
     */
    private static String metrics(String request) {
        return request.substring(request.indexOf("my.task") - 4);
    }
}
