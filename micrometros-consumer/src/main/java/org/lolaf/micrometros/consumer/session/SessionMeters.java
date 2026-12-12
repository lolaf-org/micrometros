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
package org.lolaf.micrometros.consumer.session;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.micrometer.core.instrument.Meter;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.meter.TargetCounter;
import org.lolaf.micrometros.consumer.meter.TargetMeter;
import org.lolaf.micrometros.consumer.meter.TargetMeters;
import org.lolaf.micrometros.consumer.snapshot.SessionSnapshots;
import org.lolaf.micrometros.core.catalog.MeterDefinition;

/**
 * The target meters of one session that one recording thread feeds, by meter index. For that thread only.
 */
@Slf4j
public final class SessionMeters {

    private static final int INITIAL_METERS = 64;

    private final Path directory;
    private final TargetMeters targetMeters;
    private final SessionSnapshots snapshots;
    private final long startTimeMillis;
    private final SampleClock sampleClock;
    private final int recorderIndex;
    private final List<TargetCounter> counters;
    private TargetMeter[] meters;

    SessionMeters(
            Path directory,
            TargetMeters targetMeters,
            SessionSnapshots snapshots,
            long startTimeMillis,
            SampleClock sampleClock,
            int recorderIndex) {
        this.directory = directory;
        this.targetMeters = targetMeters;
        this.snapshots = snapshots;
        this.startTimeMillis = startTimeMillis;
        this.sampleClock = sampleClock;
        this.recorderIndex = recorderIndex;
        this.counters = new ArrayList<>();
        this.meters = new TargetMeter[INITIAL_METERS];
    }

    public void add(int meterIndex, MeterDefinition definition) {
        TargetMeter meter;
        try {
            meter = targetMeters.register(definition);
        } catch (RuntimeException | LinkageError e) {
            log.error("Micrometros cannot create {} for {}: it is not exported", definition.name(), directory, e);
            return;
        }
        if (meterIndex >= meters.length) {
            meters = Arrays.copyOf(meters, Math.max(meterIndex + 1, 2 * meters.length));
        }
        meters[meterIndex] = meter;
        if (meter instanceof TargetCounter) {
            counters.add((TargetCounter) meter);
        }
        meter.distribution().ifPresent(distribution -> snapshots.add(meterIndex, definition, distribution));
    }

    /**
     * A sample whose meter is unknown or removed is ignored, never counted on another meter.
     */
    public void record(int meterIndex, int sampleTime, long value) {
        TargetMeter meter = meter(meterIndex);
        if (meter != null) {
            long reachedTime = sampleClock.reachedTime(recorderIndex) - startTimeMillis;
            sampleClock.reach(recorderIndex, startTimeMillis + SampleTime.sinceStart(sampleTime, reachedTime));
            meter.record(value);
        }
    }

    /**
     * The Micrometer meter stays if another index holds it too, as when a filter of the target registry makes one
     * meter of several.
     */
    public void remove(int meterIndex) {
        TargetMeter removed = meter(meterIndex);
        if (removed == null) {
            return;
        }
        removed.catchUp();
        meters[meterIndex] = null;
        counters.remove(removed);
        snapshots.remove(meterIndex);
        for (Meter meter : removed.meters()) {
            if (!heldByAnotherIndex(meter)) {
                targetMeters.remove(meter);
            }
        }
    }

    public void catchUpCounters() {
        counters.forEach(TargetCounter::catchUp);
    }

    /**
     * @param passTimeMillis when the pass started, since the epoch: what was recorded before is now recorded here
     */
    public void passEnded(long passTimeMillis) {
        catchUpCounters();
        sampleClock.reach(recorderIndex, passTimeMillis);
    }

    private TargetMeter meter(int meterIndex) {
        return meterIndex < meters.length ? meters[meterIndex] : null;
    }

    private boolean heldByAnotherIndex(Meter meter) {
        for (TargetMeter held : meters) {
            if (held != null && held.meters().contains(meter)) {
                return true;
            }
        }
        return false;
    }
}
