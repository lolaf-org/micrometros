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
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;

/**
 * Every test of the consumer again, with the reader dispatching to recorder threads.
 */
class MicrometrosConsumerWithRecordersTest extends MicrometrosConsumerTest {

    private static final int THREADS = 4;

    private static final int METERS = 20;

    private static final int SAMPLES_PER_THREAD_AND_METER = 500;

    @Override
    int recorders() {
        return 3;
    }

    @Test
    void the_meters_recorded_from_many_threads_reach_their_targets_exactly() throws InterruptedException {
        MicrometrosMeterRegistry producer = producer("orders", FullRingPolicy.OVERWRITE_OLDEST, 1 << 16);
        consume();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            threads.add(new Thread(() -> {
                for (int sample = 0; sample < SAMPLES_PER_THREAD_AND_METER; sample++) {
                    for (int meter = 0; meter < METERS; meter++) {
                        String route = "/" + meter;
                        producer.timer("orders.latency", "route", route).record(meter + 1L, TimeUnit.MILLISECONDS);
                        producer.counter("orders.placed", "route", route).increment();
                    }
                }
            }));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            for (int meter = 0; meter < METERS; meter++) {
                Timer timer = targetRegistry().get("orders.latency").tag("route", "/" + meter).timer();
                assertThat(timer.count()).isEqualTo(THREADS * SAMPLES_PER_THREAD_AND_METER);
                assertThat(timer.max(TimeUnit.MILLISECONDS)).isEqualTo(meter + 1);
                Counter counter = targetRegistry().get("orders.placed").tag("route", "/" + meter).counter();
                assertThat(counter.count()).isEqualTo(THREADS * SAMPLES_PER_THREAD_AND_METER);
            }
        });
    }

    @Test
    void each_recorder_reports_its_busy_time() {
        producer("orders").timer("orders.latency").record(Duration.ofMillis(10));

        consume();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(latency(targetRegistry()).count()).isEqualTo(1);
            assertThat(healthRegistry().find("micrometros.consumer.recorder.busy").functionCounters()).hasSize(3);
            assertThat(healthRegistry().get("micrometros.consumer.reader.blocked").functionCounter().count())
                    .isNotNegative();
        });
    }
}
