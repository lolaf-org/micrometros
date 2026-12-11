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

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * An application's ordinary Micrometer code: it does not know that its registry is Micrometros.
 */
final class Orders {

    private final Timer latency;

    private final DistributionSummary amount;

    private final Counter placed;

    Orders(MeterRegistry registry) {
        this.latency = Timer.builder("orders.latency")
                .serviceLevelObjectives(Duration.ofMillis(5), Duration.ofMillis(10))
                .register(registry);
        this.amount = DistributionSummary.builder("orders.amount").baseUnit("euros").register(registry);
        this.placed = Counter.builder("orders.placed").register(registry);
    }

    void place() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        latency.record(Duration.ofMillis(random.nextInt(1, 20)));
        amount.record(random.nextInt(10, 500));
        placed.increment();
    }
}
