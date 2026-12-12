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

import lombok.Getter;

import org.lolaf.micrometros.consumer.meter.TargetMeters;
import org.lolaf.micrometros.consumer.snapshot.SessionSnapshots;
import org.lolaf.micrometros.core.catalog.MeterDefinition;

/**
 * Where what a session holds is recorded: its target registry, with the meters each recording thread feeds.
 */
public final class SessionTarget {

    /**
     * Never that of another session of this consumer.
     */
    @Getter
    private final int number;
    private final TargetMeters targetMeters;
    private final SessionSnapshots snapshots;
    private final SessionMeters[] metersByRecorder;

    /**
     * @param clock the target registry's
     */
    SessionTarget(
            int number,
            Path directory,
            long startTimeMillis,
            TargetMeters targetMeters,
            SessionSnapshots snapshots,
            SampleClock clock,
            int recorderCount) {
        this.number = number;
        this.targetMeters = targetMeters;
        this.snapshots = snapshots;
        this.metersByRecorder = new SessionMeters[recorderCount];
        for (int recorderIndex = 0; recorderIndex < recorderCount; recorderIndex++) {
            metersByRecorder[recorderIndex] =
                    new SessionMeters(directory, targetMeters, snapshots, startTimeMillis, clock, recorderIndex);
        }
    }

    /**
     * For the given recording thread only.
     */
    public SessionMeters meters(int recorderIndex) {
        return metersByRecorder[recorderIndex];
    }

    /**
     * Chosen by the meter's name and tags, so that two indexes of one Micrometer meter, which a meter removed then
     * registered again has, are fed by one thread.
     */
    int recorderIndexOf(MeterDefinition definition) {
        int hash = 31 * (31 * number + definition.name().hashCode()) + definition.tags().hashCode();
        return Math.floorMod(hash, metersByRecorder.length);
    }

    void close() {
        try {
            snapshots.close();
        } finally {
            targetMeters.close();
        }
    }
}
