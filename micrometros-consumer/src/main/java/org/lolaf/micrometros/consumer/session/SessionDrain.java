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

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

import org.lolaf.micrometros.core.catalog.CatalogHandler;
import org.lolaf.micrometros.core.catalog.CatalogReader;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.lolaf.micrometros.core.ring.SampleHandler;

/**
 * Reads a session's catalog and rings, and routes each meter to the recording thread that owns it.
 */
final class SessionDrain implements CatalogHandler, SampleHandler {

    private static final int INITIAL_METERS = 64;
    private static final int NOT_ADDED = -1;
    private static final int REMOVED = -2;

    private final CatalogReader catalog;
    private final RingSetReader rings;
    private final SessionTarget target;
    private final Recording recording;
    private final long startTimeMillis;
    private final long maxSampleAgeMillis;
    private final AtomicLong expiredSamples;
    private int[] recorderIndexes;
    private long passTime;

    SessionDrain(
            CatalogReader catalog,
            RingSetReader rings,
            SessionTarget target,
            Recording recording,
            long startTimeMillis,
            long maxSampleAgeMillis) {
        this.catalog = catalog;
        this.rings = rings;
        this.target = target;
        this.recording = recording;
        this.startTimeMillis = startTimeMillis;
        this.maxSampleAgeMillis = maxSampleAgeMillis;
        this.expiredSamples = new AtomicLong();
        this.recorderIndexes = new int[INITIAL_METERS];
        Arrays.fill(recorderIndexes, NOT_ADDED);
        this.passTime = 0;
    }

    /**
     * Replays the new catalog events before the rings, which hold the samples of the meters added.
     *
     * @param nowMillis the consumer's time, since the epoch
     * @return the catalog events and samples read
     */
    int pass(long nowMillis) {
        passTime = nowMillis - startTimeMillis;
        return catalog.read(this) + rings.drain(this);
    }

    @Override
    public void meterAdded(int meterIndex, MeterDefinition definition) {
        if (meterIndex >= recorderIndexes.length) {
            int previousLength = recorderIndexes.length;
            recorderIndexes = Arrays.copyOf(recorderIndexes, Math.max(meterIndex + 1, 2 * previousLength));
            Arrays.fill(recorderIndexes, previousLength, recorderIndexes.length, NOT_ADDED);
        }
        int recorderIndex = target.recorderIndexOf(definition);
        recorderIndexes[meterIndex] = recorderIndex;
        recording.meterAdded(target, meterIndex, recorderIndex, definition);
    }

    /**
     * At once, not after the samples it may still have in the rings: the meter that may come next under its name would
     * otherwise get its Micrometer meter, with what it counted and its configuration. These samples are ignored, as
     * Micrometer no longer exports a meter once removed.
     */
    @Override
    public void meterRemoved(int meterIndex) {
        int recorderIndex = recorderIndex(meterIndex);
        if (recorderIndex >= 0) {
            recording.meterRemoved(target, meterIndex, recorderIndex);
            recorderIndexes[meterIndex] = REMOVED;
        }
    }

    /**
     * A sample too old for its window is discarded rather than recorded in the current one. A sample of a meter not
     * added yet was written after this pass read the catalog, so the catalog holds its meter by now.
     */
    @Override
    public void handle(int meterIndex, int sampleTime, long value) {
        if (passTime - SampleTime.sinceStart(sampleTime, passTime) > maxSampleAgeMillis) {
            expiredSamples.incrementAndGet();
            return;
        }
        int recorderIndex = recorderIndex(meterIndex);
        if (recorderIndex == NOT_ADDED) {
            catalog.read(this);
            recorderIndex = recorderIndex(meterIndex);
        }
        if (recorderIndex >= 0) {
            recording.sample(target, meterIndex, recorderIndex, sampleTime, value);
        }
    }

    long lostSamples() {
        return rings.lostSamples();
    }

    long droppedSamples() {
        return rings.droppedSamples();
    }

    long expiredSamples() {
        return expiredSamples.get();
    }

    private int recorderIndex(int meterIndex) {
        return meterIndex < recorderIndexes.length ? recorderIndexes[meterIndex] : NOT_ADDED;
    }
}
