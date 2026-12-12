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
package org.lolaf.micrometros.consumer.recording;

import java.util.ArrayList;
import java.util.List;

import org.lolaf.micrometros.consumer.session.RecorderProgress;
import org.lolaf.micrometros.consumer.session.Recording;
import org.lolaf.micrometros.consumer.session.SessionMeters;
import org.lolaf.micrometros.consumer.session.SessionTarget;
import org.lolaf.micrometros.core.catalog.MeterDefinition;

/**
 * The reader thread records every sample itself: the default, with no dispatch and no other thread.
 */
public final class DirectRecording implements Recording {

    private static final int ONLY_RECORDER = 0;

    private final RecorderProgress progress;
    private final List<SessionMeters> sessions;

    public DirectRecording() {
        this.progress = new RecorderProgress(1);
        this.sessions = new ArrayList<>();
    }

    @Override
    public RecorderProgress progress() {
        return progress;
    }

    @Override
    public void start() {
        // The reader thread is the only one.
    }

    @Override
    public boolean isRunning() {
        return true;
    }

    @Override
    public void stop() {
        // Everything was recorded on the reader thread already.
    }

    @Override
    public void sessionTakenUp(SessionTarget session) {
        sessions.add(session.meters(ONLY_RECORDER));
    }

    @Override
    public void meterAdded(SessionTarget session, int meterIndex, int recorderIndex, MeterDefinition definition) {
        session.meters(ONLY_RECORDER).add(meterIndex, definition);
    }

    @Override
    public void sample(SessionTarget session, int meterIndex, int recorderIndex, int sampleTime, long value) {
        session.meters(ONLY_RECORDER).record(meterIndex, sampleTime, value);
    }

    @Override
    public void meterRemoved(SessionTarget session, int meterIndex, int recorderIndex) {
        session.meters(ONLY_RECORDER).remove(meterIndex);
    }

    @Override
    public void sessionRetired(SessionTarget session) {
        SessionMeters retired = session.meters(ONLY_RECORDER);
        sessions.remove(retired);
        retired.catchUpCounters();
    }

    @Override
    public void passEnded(long passTimeMillis) {
        for (int session = 0; session < sessions.size(); session++) {
            sessions.get(session).passEnded(passTimeMillis);
        }
        progress.passFinished(ONLY_RECORDER);
    }

    @Override
    public long blockedNanos() {
        return 0;
    }
}
