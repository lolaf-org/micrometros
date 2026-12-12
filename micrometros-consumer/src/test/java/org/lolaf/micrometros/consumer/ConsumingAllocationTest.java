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

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

import com.sun.management.ThreadMXBean;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * The passes of the consumer's threads, apart from those that look for new and ended sessions.
 */
class ConsumingAllocationTest {

    private static final int WARM_UP = 20_000;

    private static final int PASSES = 50_000;

    private static final long ONE_OBJECT_PER_HUNDRED_PASSES = PASSES / 100 * 16L;

    @TempDir
    Path rootDirectory;

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void a_pass_allocates_nothing_once_warm(int recorders) {
        List<AllocationMeasure> measures = new CopyOnWriteArrayList<>();
        MicrometrosMeterRegistry producer = new MicrometrosMeterRegistry(
                MicrometrosSettings.builder().applicationName("orders").rootDirectory(rootDirectory).build());
        Timer latency = producer.timer("orders.latency");
        Counter placed = producer.counter("orders.placed");
        ConsumerSettings settings = ConsumerSettings.builder()
                .rootDirectory(rootDirectory)
                .recorders(recorders)
                .sessionDiscoveryInterval(Duration.ofHours(1))
                .idleStrategy(() -> {
                    AllocationMeasure measure = new AllocationMeasure(latency, placed);
                    measures.add(measure);
                    return measure;
                })
                .build();

        try (MicrometrosConsumer consumer = new MicrometrosConsumer(
                settings,
                (identity, sampleClock) -> new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock),
                new SimpleMeterRegistry())) {
            consumer.start();
            await().atMost(Duration.ofSeconds(60))
                    .until(() -> measures.stream().allMatch(AllocationMeasure::isOver));
        }
        producer.close();

        assertThat(measures).extracting(AllocationMeasure::allocatedBytes)
                .as("bytes allocated by each thread in %d passes", PASSES)
                .hasSize(recorders == 1 ? 1 : 1 + recorders)
                .allMatch(allocated -> allocated < ONE_OBJECT_PER_HUNDRED_PASSES);
    }

    /**
     * Called by a thread of the consumer after each pass, it records what the next one reads.
     */
    private static final class AllocationMeasure implements IdleStrategy {

        private static final long NOT_OVER = -1;

        private final Timer latency;
        private final Counter placed;
        private final ThreadMXBean threads;
        private final AtomicLong allocatedBytes;
        private int passes;
        private long allocatedBefore;

        AllocationMeasure(Timer latency, Counter placed) {
            this.latency = latency;
            this.placed = placed;
            this.threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            this.allocatedBytes = new AtomicLong(NOT_OVER);
            this.passes = 0;
            this.allocatedBefore = 0;
        }

        @Override
        public void idle(int read) {
            latency.record(1, TimeUnit.MILLISECONDS);
            placed.increment();
            passes++;
            if (passes == WARM_UP) {
                allocatedBefore = allocatedByThisThread();
            } else if (passes == WARM_UP + PASSES) {
                allocatedBytes.set(allocatedByThisThread() - allocatedBefore);
            }
            LockSupport.parkNanos(1);
        }

        private long allocatedByThisThread() {
            return threads.getThreadAllocatedBytes(Thread.currentThread().getId());
        }

        boolean isOver() {
            return allocatedBytes.get() != NOT_OVER;
        }

        long allocatedBytes() {
            return allocatedBytes.get();
        }
    }
}
