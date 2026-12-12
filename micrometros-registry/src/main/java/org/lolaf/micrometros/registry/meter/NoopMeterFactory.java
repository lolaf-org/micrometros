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
import io.micrometer.core.instrument.noop.NoopCounter;
import io.micrometer.core.instrument.noop.NoopDistributionSummary;
import io.micrometer.core.instrument.noop.NoopFunctionCounter;
import io.micrometer.core.instrument.noop.NoopFunctionTimer;
import io.micrometer.core.instrument.noop.NoopGauge;
import io.micrometer.core.instrument.noop.NoopLongTaskTimer;
import io.micrometer.core.instrument.noop.NoopTimeGauge;
import io.micrometer.core.instrument.noop.NoopTimer;

/**
 * The meters of a registry that has no session: they record nothing, and the application runs as before.
 */
public final class NoopMeterFactory implements MeterFactory {

    @Override
    public Timer timer(Meter.Id id, DistributionStatisticConfig distribution) {
        return new NoopTimer(id);
    }

    @Override
    public DistributionSummary distributionSummary(
            Meter.Id id, DistributionStatisticConfig distribution, double scale) {
        return new NoopDistributionSummary(id);
    }

    @Override
    public Counter counter(Meter.Id id) {
        return new NoopCounter(id);
    }

    @Override
    public <T> Gauge gauge(Meter.Id id, T obj, ToDoubleFunction<T> function) {
        return new NoopGauge(id);
    }

    @Override
    public <T> TimeGauge timeGauge(Meter.Id id, T obj, TimeUnit functionUnit, ToDoubleFunction<T> function) {
        return new NoopTimeGauge(id);
    }

    @Override
    public LongTaskTimer longTaskTimer(Meter.Id id, DistributionStatisticConfig distribution) {
        return new NoopLongTaskTimer(id);
    }

    @Override
    public <T> FunctionCounter functionCounter(Meter.Id id, T obj, ToDoubleFunction<T> function) {
        return new NoopFunctionCounter(id);
    }

    @Override
    public <T> FunctionTimer functionTimer(
            Meter.Id id,
            T obj,
            ToLongFunction<T> countFunction,
            ToDoubleFunction<T> totalTimeFunction,
            TimeUnit totalTimeFunctionUnit) {
        return new NoopFunctionTimer(id);
    }

    @Override
    public void meterRemoved(Meter meter) {
        // Nothing was written anywhere for it.
    }

    @Override
    public void close() {
        // No session to close.
    }
}
