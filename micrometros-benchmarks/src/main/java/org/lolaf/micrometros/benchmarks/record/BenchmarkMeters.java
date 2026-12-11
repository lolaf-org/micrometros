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
package org.lolaf.micrometros.benchmarks.record;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.Value;

import org.lolaf.micrometros.benchmarks.meter.Distribution;

/**
 * The meters every benchmark records into, defined the same way on every registry.
 */
@Value
class BenchmarkMeters {

    Timer timer;

    DistributionSummary summary;

    Counter counter;

    static BenchmarkMeters register(MeterRegistry registry, Distribution distribution) {
        return new BenchmarkMeters(
                distribution.applyTo(Timer.builder("orders.latency").tag("route", "/orders"))
                        .register(registry),
                distribution.applyTo(DistributionSummary.builder("orders.size")
                                .tag("route", "/orders")
                                .baseUnit("bytes"))
                        .register(registry),
                Counter.builder("orders.placed").tag("route", "/orders").register(registry));
    }
}
