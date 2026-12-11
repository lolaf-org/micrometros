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

import static org.lolaf.micrometros.consumer.recording.DispatchEntry.METER_ADDED;
import static org.lolaf.micrometros.consumer.recording.DispatchEntry.METER_REMOVED;
import static org.lolaf.micrometros.consumer.recording.DispatchEntry.PASS_ENDED;
import static org.lolaf.micrometros.consumer.recording.DispatchEntry.SESSION_ADDED;
import static org.lolaf.micrometros.consumer.recording.DispatchEntry.SESSION_RETIRED;
import static org.lolaf.micrometros.consumer.recording.DispatchEntry.SESSION_SELECTED;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.lolaf.micrometros.consumer.session.SessionTarget;
import org.lolaf.micrometros.consumer.threading.TimeCounter;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.ring.Ring;

/**
 * The reader thread's side of one recorder: what it dispatches to it.
 */
final class RecorderDispatch {

    private static final long FULL_RING_WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(10);

    private static final int NO_SESSION = -1;

    private final Ring dispatchRing;
    private final RecorderThread recorderThread;
    private final TimeCounter blockedTime;
    private int selectedSessionNumber;

    RecorderDispatch(Ring dispatchRing, RecorderThread recorderThread, TimeCounter blockedTime) {
        this.dispatchRing = dispatchRing;
        this.recorderThread = recorderThread;
        this.blockedTime = blockedTime;
        this.selectedSessionNumber = NO_SESSION;
    }

    void sessionAdded(SessionTarget session) {
        recorderThread.handOver(session);
        dispatch(SESSION_ADDED, 0, 0);
    }

    void meterAdded(SessionTarget session, int meterIndex, MeterDefinition definition) {
        select(session);
        recorderThread.handOver(definition);
        dispatch(METER_ADDED, meterIndex, 0);
    }

    void sample(SessionTarget session, int meterIndex, int sampleTime, long value) {
        select(session);
        dispatch(meterIndex, sampleTime, value);
    }

    void meterRemoved(SessionTarget session, int meterIndex) {
        select(session);
        dispatch(METER_REMOVED, meterIndex, 0);
    }

    void sessionRetired(SessionTarget session) {
        dispatch(SESSION_RETIRED, session.number(), 0);
    }

    void passEnded(long passTimeMillis) {
        dispatch(PASS_ENDED, 0, passTimeMillis);
    }

    private void select(SessionTarget session) {
        if (session.number() != selectedSessionNumber) {
            selectedSessionNumber = session.number();
            dispatch(SESSION_SELECTED, selectedSessionNumber, 0);
        }
    }

    private void dispatch(int meterIndexOrKind, int timeOrNumber, long value) {
        if (!dispatchRing.hasRoom()) {
            waitForRoom();
        }
        dispatchRing.write(meterIndexOrKind, timeOrNumber, value);
    }

    private void waitForRoom() {
        long start = System.nanoTime();
        do {
            if (!recorderThread.isRunning()) {
                throw new IllegalStateException("A recorder thread failed: nothing empties its dispatch ring");
            }
            LockSupport.parkNanos(FULL_RING_WAIT_NANOS);
        } while (!dispatchRing.hasRoom());
        blockedTime.add(System.nanoTime() - start);
    }
}
