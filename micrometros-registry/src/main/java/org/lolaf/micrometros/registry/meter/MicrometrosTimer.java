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

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import io.micrometer.core.instrument.AbstractMeter;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.util.TimeUtils;

import org.lolaf.micrometros.registry.ring.RingAssignments;
import org.lolaf.micrometros.registry.ring.SampleTimes;

/**
 * A timer that writes each duration to the ring of the recording thread and keeps nothing: the consumer computes
 * its statistics, and writes them back at an interval.
 */
public final class MicrometrosTimer extends AbstractMeter implements Timer, IndexedMeter {

    private final int meterIndex;
    private final RingAssignments rings;
    private final SampleTimes sampleTimes;
    private final Clock clock;
    private final TimeUnit baseTimeUnit;
    private final MeterStatistics statistics;

    MicrometrosTimer(
            Meter.Id id,
            int meterIndex,
            RingAssignments rings,
            SampleTimes sampleTimes,
            Clock clock,
            TimeUnit baseTimeUnit,
            MeterStatistics statistics) {
        super(id);
        this.meterIndex = meterIndex;
        this.rings = rings;
        this.sampleTimes = sampleTimes;
        this.clock = clock;
        this.baseTimeUnit = baseTimeUnit;
        this.statistics = statistics;
    }

    @Override
    public int meterIndex() {
        return meterIndex;
    }

    @Override
    public void record(long amount, TimeUnit unit) {
        if (amount >= 0) {
            rings.ofCurrentThread().write(meterIndex, sampleTimes.now(), unit.toNanos(amount));
        }
    }

    @Override
    public <T> T record(Supplier<T> f) {
        long start = clock.monotonicTime();
        try {
            return f.get();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public boolean record(BooleanSupplier f) {
        long start = clock.monotonicTime();
        try {
            return f.getAsBoolean();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public int record(IntSupplier f) {
        long start = clock.monotonicTime();
        try {
            return f.getAsInt();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public long record(LongSupplier f) {
        long start = clock.monotonicTime();
        try {
            return f.getAsLong();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public double record(DoubleSupplier f) {
        long start = clock.monotonicTime();
        try {
            return f.getAsDouble();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public <T> T recordCallable(Callable<T> f) throws Exception {
        long start = clock.monotonicTime();
        try {
            return f.call();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public void record(Runnable f) {
        long start = clock.monotonicTime();
        try {
            f.run();
        } finally {
            recordSince(start);
        }
    }

    @Override
    public long count() {
        return statistics.count();
    }

    @Override
    public double totalTime(TimeUnit unit) {
        return TimeUtils.nanosToUnit(statistics.total(), unit);
    }

    @Override
    public double max(TimeUnit unit) {
        return TimeUtils.nanosToUnit(statistics.max(), unit);
    }

    @Override
    public TimeUnit baseTimeUnit() {
        return baseTimeUnit;
    }

    @Override
    public HistogramSnapshot takeSnapshot() {
        return statistics.takeSnapshot();
    }

    private void recordSince(long start) {
        record(clock.monotonicTime() - start, TimeUnit.NANOSECONDS);
    }
}
