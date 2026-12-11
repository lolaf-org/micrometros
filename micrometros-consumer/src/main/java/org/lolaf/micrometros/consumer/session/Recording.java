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

import org.lolaf.micrometros.core.catalog.MeterDefinition;

/**
 * How what the reader thread reads reaches the target meters: recorded on the reader thread itself, or handed to
 * the recorder thread that owns the meter. Called by the reader thread only, in the order read.
 */
public interface Recording {

    /**
     * @return how far the recording threads are, the reader counting as one when it records itself
     */
    RecorderProgress progress();

    void start();

    /**
     * @return whether every thread it started is alive
     */
    boolean isRunning();

    /**
     * Returns once everything handed over is recorded.
     */
    void stop();

    /**
     * Before anything of that session comes.
     */
    void sessionTakenUp(SessionTarget session);

    void meterAdded(SessionTarget session, int meterIndex, int recorderIndex, MeterDefinition definition);

    void sample(SessionTarget session, int meterIndex, int recorderIndex, int sampleTime, long value);

    void meterRemoved(SessionTarget session, int meterIndex, int recorderIndex);

    /**
     * Nothing more of that session comes, and its counters are read a last time. Its target registry may close once
     * every recording thread has finished the current pass.
     */
    void sessionRetired(SessionTarget session);

    void passEnded(long passTimeMillis);

    /**
     * @return the time the reader thread spent waiting for a recorder to make room
     */
    long blockedNanos();
}
