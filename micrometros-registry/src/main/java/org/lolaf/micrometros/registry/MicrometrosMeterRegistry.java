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

import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Measurement;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.distribution.pause.PauseDetector;
import io.micrometer.core.instrument.noop.NoopMeter;

import org.lolaf.micrometros.registry.meter.MeterFactory;

/**
 * A registry whose timers, distribution summaries and counters do nothing on the recording thread but write the
 * value to memory shared with a consumer, which keeps the statistics and exports them.
 *
 * <p>A timer's or a distribution summary's count, total, maximum and percentiles are those the consumer last wrote
 * back, so a few seconds old, and zero without a consumer: see {@link MicrometrosSettings#snapshotInterval()}. Their
 * histogram is empty here. The other meters read their current values.
 *
 * <p>A thread of the registry reads the gauges, the function meters and the long task timers at an interval, and the
 * consumer exports what it last read.
 *
 * <p>It never fails the application: if the shared memory cannot be created, it logs one error and its meters
 * record nothing.
 */
public class MicrometrosMeterRegistry extends MeterRegistry {

    private static final TimeUnit BASE_TIME_UNIT = TimeUnit.SECONDS;

    private final MeterFactory meterFactory;

    /**
     * @throws IllegalArgumentException if a setting is out of range
     */
    public MicrometrosMeterRegistry(MicrometrosSettings settings) {
        this(settings, Clock.SYSTEM, settings.cachedClock());
    }

    /**
     * @param clock read at each sample: the cached clock of the settings is not used
     * @throws IllegalArgumentException if a setting is out of range
     */
    public MicrometrosMeterRegistry(MicrometrosSettings settings, Clock clock) {
        this(settings, clock, false);
    }

    private MicrometrosMeterRegistry(MicrometrosSettings settings, Clock clock, boolean cachedClock) {
        super(clock);
        this.meterFactory = MeterFactories.create(settings, clock, cachedClock, BASE_TIME_UNIT);
        config().onMeterRemoved(meterFactory::meterRemoved);
    }

    /**
     * Tells the consumer that no more samples come: it drains what is left and deletes the session.
     */
    @Override
    public void close() {
        super.close();
        meterFactory.close();
    }

    @Override
    protected Timer newTimer(Meter.Id id, DistributionStatisticConfig distribution, PauseDetector pauseDetector) {
        return meterFactory.timer(id, distribution);
    }

    @Override
    protected DistributionSummary newDistributionSummary(
            Meter.Id id, DistributionStatisticConfig distribution, double scale) {
        return meterFactory.distributionSummary(id, distribution, scale);
    }

    @Override
    protected Counter newCounter(Meter.Id id) {
        return meterFactory.counter(id);
    }

    @Override
    protected <T> Gauge newGauge(Meter.Id id, T obj, ToDoubleFunction<T> valueFunction) {
        return meterFactory.gauge(id, obj, valueFunction);
    }

    @Override
    protected <T> TimeGauge newTimeGauge(
            Meter.Id id, T obj, TimeUnit valueFunctionUnit, ToDoubleFunction<T> valueFunction) {
        return meterFactory.timeGauge(id, obj, valueFunctionUnit, valueFunction);
    }

    @Override
    protected LongTaskTimer newLongTaskTimer(Meter.Id id, DistributionStatisticConfig distribution) {
        return meterFactory.longTaskTimer(id, distribution);
    }

    @Override
    protected <T> FunctionTimer newFunctionTimer(
            Meter.Id id,
            T obj,
            ToLongFunction<T> countFunction,
            ToDoubleFunction<T> totalTimeFunction,
            TimeUnit totalTimeFunctionUnit) {
        return meterFactory.functionTimer(
                id, obj, countFunction, totalTimeFunction, totalTimeFunctionUnit);
    }

    @Override
    protected <T> FunctionCounter newFunctionCounter(Meter.Id id, T obj, ToDoubleFunction<T> countFunction) {
        return meterFactory.functionCounter(id, obj, countFunction);
    }

    @Override
    protected Meter newMeter(Meter.Id id, Meter.Type type, Iterable<Measurement> measurements) {
        return new NoopMeter(id);
    }

    @Override
    protected TimeUnit getBaseTimeUnit() {
        return BASE_TIME_UNIT;
    }

    /**
     * Nothing, so that what the application left unset reaches the consumer unset and its registry applies its
     * own defaults.
     */
    @Override
    protected DistributionStatisticConfig defaultHistogramConfig() {
        return DistributionStatisticConfig.NONE;
    }
}
