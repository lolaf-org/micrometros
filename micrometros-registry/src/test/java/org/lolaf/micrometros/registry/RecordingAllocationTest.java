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

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import com.sun.management.ThreadMXBean;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A first guard on the hot path, before the benchmarks measure it properly.
 */
class RecordingAllocationTest {

    private static final int WARM_UP = 200_000;

    private static final int RECORDINGS = 1_000_000;

    private static final long ONE_OBJECT_PER_THOUSAND_RECORDINGS = RECORDINGS / 1_000 * 16L;

    @TempDir
    Path rootDirectory;

    @Test
    void recording_allocates_nothing_once_warm() {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(
                MicrometrosSettings.builder().applicationName("order-gateway").rootDirectory(rootDirectory).build());
        Timer timer = registry.timer("order.latency");
        DistributionSummary summary = registry.summary("order.size");
        Counter counter = registry.counter("orders");
        record(timer, summary, counter, WARM_UP);
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();

        long before = threads.getThreadAllocatedBytes(thread);
        record(timer, summary, counter, RECORDINGS);
        long allocated = threads.getThreadAllocatedBytes(thread) - before;

        assertThat(allocated)
                .as("bytes allocated by %d recordings of each meter", RECORDINGS)
                .isLessThan(ONE_OBJECT_PER_THOUSAND_RECORDINGS);
    }

    private static void record(Timer timer, DistributionSummary summary, Counter counter, int recordings) {
        for (int recording = 0; recording < recordings; recording++) {
            timer.record(recording, TimeUnit.NANOSECONDS);
            summary.record(recording);
            counter.increment();
        }
    }
}
