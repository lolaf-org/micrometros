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

import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.cumulative.CumulativeFunctionCounter;
import io.micrometer.core.instrument.cumulative.CumulativeFunctionTimer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.internal.DefaultGauge;
import io.micrometer.core.instrument.internal.DefaultLongTaskTimer;
import io.micrometer.core.instrument.noop.NoopCounter;
import io.micrometer.core.instrument.noop.NoopDistributionSummary;
import io.micrometer.core.instrument.noop.NoopTimer;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.session.Session;
import org.lolaf.micrometros.core.snapshot.SnapshotRow;
import org.lolaf.micrometros.registry.polling.MeterPoller;
import org.lolaf.micrometros.registry.ring.RingAssignments;
import org.lolaf.micrometros.registry.ring.SampleTimes;

/**
 * The meters of a registry that has a session. One that records is entered in the catalog before the application
 * gets it, so that the consumer knows it before its first sample; a polled one, once it was polled.
 */
@Slf4j
public final class SessionMeterFactory implements MeterFactory {

    private static final double[] NO_PERCENTILES = {};

    private final Session session;
    private final RingAssignments rings;
    private final SampleTimes sampleTimes;
    private final Clock clock;
    private final TimeUnit baseTimeUnit;
    private final MeterPoller poller;
    private final AtomicBoolean failureLogged;
    private final AtomicBoolean snapshotFailureLogged;
    private final AtomicBoolean longTaskDistributionLogged;

    /**
     * @param sampleTimes     closed with this factory
     * @param pollingInterval how often the polled meters are read, positive
     */
    public SessionMeterFactory(
            Session session, Clock clock, SampleTimes sampleTimes, TimeUnit baseTimeUnit, Duration pollingInterval) {
        this.session = session;
        this.rings = new RingAssignments(session.rings());
        this.sampleTimes = sampleTimes;
        this.clock = clock;
        this.baseTimeUnit = baseTimeUnit;
        this.poller = new MeterPoller(session.catalog(), session.polledRows(), pollingInterval);
        this.failureLogged = new AtomicBoolean();
        this.snapshotFailureLogged = new AtomicBoolean();
        this.longTaskDistributionLogged = new AtomicBoolean();
    }

    @Override
    public Timer timer(Meter.Id id, DistributionStatisticConfig distribution) {
        return create(id, NoopTimer::new, () -> {
            double[] percentiles = percentiles(distribution);
            SnapshotRow row = snapshotRow(id, percentiles);
            int meterIndex = session.catalog().add(MeterDefinitions.timer(id, distribution, indexOf(row)));
            return new MicrometrosTimer(
                    id, meterIndex, rings, sampleTimes, clock, baseTimeUnit, statistics(row, percentiles));
        });
    }

    @Override
    public DistributionSummary distributionSummary(
            Meter.Id id, DistributionStatisticConfig distribution, double scale) {
        return create(id, NoopDistributionSummary::new, () -> {
            double[] percentiles = percentiles(distribution);
            SnapshotRow row = snapshotRow(id, percentiles);
            int meterIndex = session.catalog().add(
                    MeterDefinitions.distributionSummary(id, distribution, scale, indexOf(row)));
            return new MicrometrosDistributionSummary(
                    id, meterIndex, rings, sampleTimes, statistics(row, percentiles));
        });
    }

    @Override
    public Counter counter(Meter.Id id) {
        return create(id, NoopCounter::new, () -> {
            CounterRow row = session.counterRows().allocate();
            int meterIndex = session.catalog().add(MeterDefinitions.counter(id, row.index()));
            return new MicrometrosCounter(id, meterIndex, rings, row);
        });
    }

    @Override
    public <T> Gauge gauge(Meter.Id id, T obj, ToDoubleFunction<T> function) {
        Gauge gauge = new DefaultGauge<>(id, obj, function);
        poller.add(gauge, rowIndex -> MeterDefinitions.gauge(id, rowIndex),
                row -> row.set(PolledRow.VALUE, gauge.value()));
        return gauge;
    }

    @Override
    public <T> TimeGauge timeGauge(Meter.Id id, T obj, TimeUnit functionUnit, ToDoubleFunction<T> function) {
        TimeGauge gauge = new MicrometrosTimeGauge<>(id, obj, functionUnit, function, baseTimeUnit);
        poller.add(gauge, rowIndex -> MeterDefinitions.timeGauge(id, rowIndex),
                row -> row.set(PolledRow.VALUE, gauge.value(TimeUnit.NANOSECONDS)));
        return gauge;
    }

    @Override
    public LongTaskTimer longTaskTimer(Meter.Id id, DistributionStatisticConfig distribution) {
        warnOfDistribution(id, distribution);
        LongTaskTimer timer = new DefaultLongTaskTimer(id, clock, baseTimeUnit, distribution, false);
        poller.add(timer, rowIndex -> MeterDefinitions.longTaskTimer(id, rowIndex), row -> {
            row.set(PolledRow.COUNT, timer.activeTasks());
            row.set(PolledRow.TOTAL_NANOS, timer.duration(TimeUnit.NANOSECONDS));
            row.set(PolledRow.MAX_NANOS, timer.max(TimeUnit.NANOSECONDS));
        });
        return timer;
    }

    @Override
    public <T> FunctionCounter functionCounter(Meter.Id id, T obj, ToDoubleFunction<T> function) {
        FunctionCounter counter = new CumulativeFunctionCounter<>(id, obj, function);
        poller.add(counter, rowIndex -> MeterDefinitions.functionCounter(id, rowIndex),
                row -> row.set(PolledRow.VALUE, counter.count()));
        return counter;
    }

    @Override
    public <T> FunctionTimer functionTimer(
            Meter.Id id,
            T obj,
            ToLongFunction<T> countFunction,
            ToDoubleFunction<T> totalTimeFunction,
            TimeUnit totalTimeFunctionUnit) {
        FunctionTimer timer = new CumulativeFunctionTimer<>(
                id, obj, countFunction, totalTimeFunction, totalTimeFunctionUnit, baseTimeUnit);
        poller.add(timer, rowIndex -> MeterDefinitions.functionTimer(id, rowIndex), row -> {
            row.set(PolledRow.COUNT, timer.count());
            row.set(PolledRow.TOTAL_NANOS, timer.totalTime(TimeUnit.NANOSECONDS));
        });
        return timer;
    }

    @Override
    public void meterRemoved(Meter meter) {
        try {
            if (meter instanceof IndexedMeter) {
                session.catalog().remove(((IndexedMeter) meter).meterIndex());
            } else {
                poller.remove(meter);
            }
        } catch (UncheckedIOException e) {
            log.error("Micrometros cannot tell its consumer that the meter {} was removed: it stays exported",
                    meter.getId(), e);
        }
    }

    @Override
    public void close() {
        poller.close();
        sampleTimes.close();
        session.close();
    }

    /**
     * @return null if the application wants no snapshots, or if there is no place for this one: the meter records all
     *         the same
     */
    private SnapshotRow snapshotRow(Meter.Id id, double[] percentiles) {
        if (session.file().snapshotInterval().isZero()) {
            return null;
        }
        try {
            return session.snapshotRows().allocate(percentiles.length);
        } catch (UncheckedIOException | IllegalArgumentException e) {
            if (snapshotFailureLogged.compareAndSet(false, true)) {
                log.warn("Micrometros cannot give the application the statistics of {}: they read as zero here, and are "
                        + "still exported. It is not logged again for the others", id, e);
            }
            return null;
        }
    }

    private static MeterStatistics statistics(SnapshotRow row, double[] percentiles) {
        return row == null ? new NoStatistics() : new ConsumerStatistics(row, percentiles);
    }

    private static Integer indexOf(SnapshotRow row) {
        return row == null ? null : row.index();
    }

    private static double[] percentiles(DistributionStatisticConfig distribution) {
        double[] percentiles = distribution.getPercentiles();
        return percentiles == null ? NO_PERCENTILES : percentiles;
    }

    private void warnOfDistribution(Meter.Id id, DistributionStatisticConfig distribution) {
        boolean asked = distribution.isPublishingPercentiles() || distribution.isPublishingHistogram();
        if (asked && longTaskDistributionLogged.compareAndSet(false, true)) {
            log.warn("Micrometros does not export the percentiles nor the histogram of a long task timer, asked for {}: "
                    + "only its active tasks, their duration and the longest. It is not logged again for the others",
                    id);
        }
    }

    private <M> M create(Meter.Id id, Function<Meter.Id, M> noopOnFailure, Supplier<M> creation) {
        try {
            return creation.get();
        } catch (UncheckedIOException | IllegalArgumentException e) {
            logFailure(id, e);
            return noopOnFailure.apply(id);
        }
    }

    private void logFailure(Meter.Id id, RuntimeException failure) {
        if (failureLogged.compareAndSet(false, true)) {
            log.error("Micrometros cannot enter the meter {} in its catalog: it records nothing. "
                            + "The next such failures are logged at debug level", id, failure);
        } else {
            log.debug("Micrometros cannot enter the meter {} in its catalog: it records nothing", id, failure);
        }
    }
}
