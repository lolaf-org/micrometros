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

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * How many drain passes each recording thread has finished, and the time of the last.
 */
public final class RecorderProgress {

    private final AtomicLongArray finishedPasses;
    private final AtomicLongArray finishedTimes;

    public RecorderProgress(int recorderCount) {
        this.finishedPasses = new AtomicLongArray(recorderCount);
        this.finishedTimes = new AtomicLongArray(recorderCount);
    }

    public int recorderCount() {
        return finishedPasses.length();
    }

    /**
     * For the recording thread itself.
     */
    public void passFinished(int recorderIndex, long passTimeMillis) {
        finishedTimes.setRelease(recorderIndex, passTimeMillis);
        finishedPasses.setRelease(recorderIndex, finishedPasses.get(recorderIndex) + 1);
    }

    /**
     * @return the time up to which that recorder has recorded every sample of every session
     */
    long finishedTime(int recorderIndex) {
        return finishedTimes.get(recorderIndex);
    }

    /**
     * @return the passes that every recording thread has finished
     */
    public long passesFinishedByAll() {
        long lowest = Long.MAX_VALUE;
        for (int recorderIndex = 0; recorderIndex < finishedPasses.length(); recorderIndex++) {
            lowest = Math.min(lowest, finishedPasses.get(recorderIndex));
        }
        return lowest;
    }
}
