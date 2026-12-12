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
package org.lolaf.micrometros.registry.meter;

import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;

/**
 * Builds the meters of the registry. None of its methods fails: a meter that cannot be built is one that records
 * nothing.
 */
public interface MeterFactory {

    Timer timer(Meter.Id id, DistributionStatisticConfig distribution);

    DistributionSummary distributionSummary(Meter.Id id, DistributionStatisticConfig distribution, double scale);

    Counter counter(Meter.Id id);

    <T> Gauge gauge(Meter.Id id, T obj, ToDoubleFunction<T> function);

    <T> TimeGauge timeGauge(Meter.Id id, T obj, TimeUnit functionUnit, ToDoubleFunction<T> function);

    LongTaskTimer longTaskTimer(Meter.Id id, DistributionStatisticConfig distribution);

    <T> FunctionCounter functionCounter(Meter.Id id, T obj, ToDoubleFunction<T> function);

    <T> FunctionTimer functionTimer(
            Meter.Id id,
            T obj,
            ToLongFunction<T> countFunction,
            ToDoubleFunction<T> totalTimeFunction,
            TimeUnit totalTimeFunctionUnit);

    /**
     * Told of every meter the registry removes, its own or not.
     */
    void meterRemoved(Meter meter);

    void close();
}
