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
package org.lolaf.micrometros.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * What becomes of the samples when a thread records more than its ring holds before the consumer reads it, and how
 * the consumer tells: here it starts only once everything is recorded.
 */
@UtilityClass
public class FullRingExample {

    private static final int RING_CAPACITY = 1024;

    private static final int SAMPLES = 3_000;

    private static final int TIME_TO_READ_MILLIS = 500;

    public static void main(String[] args) throws IOException, InterruptedException {
        System.out.printf("%d samples, numbered from 1, in a ring of %d%n", SAMPLES, RING_CAPACITY);
        for (FullRingPolicy policy : FullRingPolicy.values()) {
            run(policy);
        }
    }

    private static void run(FullRingPolicy policy) throws IOException, InterruptedException {
        Path rootDirectory = Files.createTempDirectory("micrometros-full-ring");
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("shop")
                .rootDirectory(rootDirectory)
                .ringCapacity(RING_CAPACITY)
                .fullRingPolicy(policy)
                .build());
        DistributionSummary samples = registry.summary("samples");
        for (int number = 1; number <= SAMPLES; number++) {
            samples.record(number);
        }

        AtomicReference<MeterRegistry> exported = new AtomicReference<>();
        MeterRegistry healthRegistry = new SimpleMeterRegistry();
        try (MicrometrosConsumer consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).build(),
                (identity, sampleClock) -> {
                    exported.set(new SimpleMeterRegistry(SimpleConfig.DEFAULT, sampleClock));
                    return exported.get();
                },
                healthRegistry)) {
            consumer.start();
            Thread.sleep(TIME_TO_READ_MILLIS);
            DistributionSummary read = exported.get().get("samples").summary();
            System.out.printf("%-16s  exported %d, the last being number %.0f; lost %.0f, dropped %.0f%n",
                    policy, read.count(), read.max(),
                    healthRegistry.get("micrometros.consumer.samples.lost").functionCounter().count(),
                    healthRegistry.get("micrometros.consumer.samples.dropped").functionCounter().count());
            registry.close();
        }
    }
}
