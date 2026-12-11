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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.noop.NoopCounter;
import io.micrometer.core.instrument.noop.NoopDistributionSummary;
import io.micrometer.core.instrument.noop.NoopTimer;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.core.session.Session;
import org.lolaf.micrometros.registry.ring.RingAssignments;
import org.lolaf.micrometros.registry.ring.SampleTimes;

/**
 * The meters of a registry that has a session: each is entered in the catalog before the application gets it, so
 * that the consumer knows a meter before its first sample.
 */
@Slf4j
public final class SessionMeterFactory implements MeterFactory {

    private final Session session;
    private final RingAssignments rings;
    private final SampleTimes sampleTimes;
    private final Clock clock;
    private final TimeUnit baseTimeUnit;
    private final AtomicBoolean failureLogged;

    /**
     * @param sampleTimes closed with this factory
     */
    public SessionMeterFactory(Session session, Clock clock, SampleTimes sampleTimes, TimeUnit baseTimeUnit) {
        this.session = session;
        this.rings = new RingAssignments(session.rings());
        this.sampleTimes = sampleTimes;
        this.clock = clock;
        this.baseTimeUnit = baseTimeUnit;
        this.failureLogged = new AtomicBoolean();
    }

    @Override
    public Timer timer(Meter.Id id, DistributionStatisticConfig distribution) {
        return create(id, NoopTimer::new, () -> {
            int meterIndex = session.catalog().add(MeterDefinitions.timer(id, distribution));
            return new MicrometrosTimer(id, meterIndex, rings, sampleTimes, clock, baseTimeUnit);
        });
    }

    @Override
    public DistributionSummary distributionSummary(
            Meter.Id id, DistributionStatisticConfig distribution, double scale) {
        return create(id, NoopDistributionSummary::new, () -> {
            int meterIndex =
                    session.catalog().add(MeterDefinitions.distributionSummary(id, distribution, scale));
            return new MicrometrosDistributionSummary(id, meterIndex, rings, sampleTimes);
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
    public void meterRemoved(Meter meter) {
        if (!(meter instanceof IndexedMeter)) {
            return;
        }
        try {
            session.catalog().remove(((IndexedMeter) meter).meterIndex());
        } catch (UncheckedIOException e) {
            log.error("Micrometros cannot tell its consumer that the meter {} was removed: it stays exported",
                    meter.getId(), e);
        }
    }

    @Override
    public void close() {
        sampleTimes.close();
        session.close();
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
