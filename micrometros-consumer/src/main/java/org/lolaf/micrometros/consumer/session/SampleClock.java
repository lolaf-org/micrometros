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

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;

import io.micrometer.core.instrument.Clock;

/**
 * The clock of a target registry: the time up to which its producer has been drained and recorded. Each recording
 * thread has reached either the newest sample it recorded for this session or the last pass it finished, and the
 * clock is the lowest of them, so it never goes back.
 */
public final class SampleClock implements Clock {

    private final RecorderProgress progress;
    private final AtomicLongArray reachedTimes;

    SampleClock(long wallTimeMillis, RecorderProgress progress) {
        this.progress = progress;
        this.reachedTimes = new AtomicLongArray(progress.recorderCount());
        for (int recorderIndex = 0; recorderIndex < reachedTimes.length(); recorderIndex++) {
            reachedTimes.set(recorderIndex, wallTimeMillis);
        }
    }

    @Override
    public long wallTime() {
        long wallTime = Long.MAX_VALUE;
        for (int recorderIndex = 0; recorderIndex < reachedTimes.length(); recorderIndex++) {
            wallTime = Math.min(wallTime,
                    Math.max(reachedTimes.get(recorderIndex), progress.finishedTime(recorderIndex)));
        }
        return wallTime;
    }

    @Override
    public long monotonicTime() {
        return TimeUnit.MILLISECONDS.toNanos(wallTime());
    }

    long reachedTime(int recorderIndex) {
        return reachedTimes.get(recorderIndex);
    }

    /**
     * For that recorder's thread only.
     */
    void reach(int recorderIndex, long wallTimeMillis) {
        if (wallTimeMillis > reachedTimes.get(recorderIndex)) {
            reachedTimes.setRelease(recorderIndex, wallTimeMillis);
        }
    }
}
