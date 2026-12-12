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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.lolaf.micrometros.consumer.session.RecorderProgress;
import org.lolaf.micrometros.consumer.session.SessionMeters;
import org.lolaf.micrometros.consumer.session.SessionTarget;
import org.lolaf.micrometros.consumer.threading.StoppableThread;
import org.lolaf.micrometros.consumer.threading.TimeCounter;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.ring.RingReader;
import org.lolaf.micrometros.core.ring.SampleHandler;

/**
 * A thread that alone creates, feeds and removes its share of the target meters, from what the reader thread
 * dispatches to it in order.
 */
@Slf4j
final class RecorderThread implements SampleHandler {

    private final int recorderIndex;
    private final RingReader dispatchRing;
    private final Queue<SessionTarget> addedSessions;
    private final Queue<MeterDefinition> addedMeters;
    private final RecorderProgress progress;
    private final IdleStrategy idleStrategy;
    private final TimeCounter busyTime;
    private final Map<Integer, SessionMeters> sessionsByNumber;
    private final List<SessionMeters> sessions;
    private final StoppableThread thread;
    private SessionMeters selectedSession;

    RecorderThread(
            int recorderIndex,
            RingReader dispatchRing,
            RecorderProgress progress,
            IdleStrategy idleStrategy,
            MeterRegistry healthRegistry) {
        this.recorderIndex = recorderIndex;
        this.dispatchRing = dispatchRing;
        this.addedSessions = new ConcurrentLinkedQueue<>();
        this.addedMeters = new ConcurrentLinkedQueue<>();
        this.progress = progress;
        this.idleStrategy = idleStrategy;
        this.busyTime = new TimeCounter(healthRegistry, "micrometros.consumer.recorder.busy",
                "Time a recorder thread spent recording rather than waiting: near one second per second, it cannot"
                        + " keep up",
                "recorder", Integer.toString(recorderIndex));
        this.sessionsByNumber = new HashMap<>();
        this.sessions = new ArrayList<>();
        this.thread = new StoppableThread("micrometros-recorder-" + recorderIndex, this::run, failure ->
                log.error("Micrometros recorder {} records nothing any more: its thread failed",
                        recorderIndex, failure));
    }

    void start() {
        thread.start();
    }

    boolean isRunning() {
        return thread.isAlive();
    }

    /**
     * For the reader thread once it dispatches no more. Returns once everything dispatched is recorded.
     */
    void stop() {
        thread.stop();
    }

    /**
     * Before the dispatch entry that tells the recorder to take it.
     */
    void handOver(SessionTarget session) {
        addedSessions.add(session);
    }

    /**
     * Before the dispatch entry that tells the recorder to take it.
     */
    void handOver(MeterDefinition definition) {
        addedMeters.add(definition);
    }

    /**
     * A failure is logged and the entry skipped: a recorder that stopped would leave the reader waiting for room.
     */
    @Override
    public void handle(int meterIndexOrKind, int timeOrNumber, long value) {
        try {
            if (meterIndexOrKind >= 0) {
                selectedSession.record(meterIndexOrKind, timeOrNumber, value);
            } else {
                handleEvent(meterIndexOrKind, timeOrNumber, value);
            }
        } catch (RuntimeException e) {
            log.error("Micrometros recorder {} skips a dispatch entry", recorderIndex, e);
        }
    }

    private void handleEvent(int kind, int number, long value) {
        switch (kind) {
            case SESSION_ADDED:
                addSession(addedSessions.remove());
                break;
            case SESSION_SELECTED:
                selectedSession = sessionsByNumber.get(number);
                break;
            case SESSION_RETIRED:
                retireSession(number);
                break;
            case METER_ADDED:
                selectedSession.add(number, addedMeters.remove());
                break;
            case METER_REMOVED:
                selectedSession.remove(number);
                break;
            case PASS_ENDED:
                passEnded(value);
                break;
            default:
                throw new IllegalStateException("Unknown dispatch entry " + kind);
        }
    }

    private void addSession(SessionTarget session) {
        SessionMeters meters = session.meters(recorderIndex);
        sessionsByNumber.put(session.number(), meters);
        sessions.add(meters);
    }

    private void retireSession(int number) {
        SessionMeters retired = sessionsByNumber.remove(number);
        sessions.remove(retired);
        retired.catchUpCounters();
    }

    private void passEnded(long passTimeMillis) {
        try {
            for (int session = 0; session < sessions.size(); session++) {
                sessions.get(session).passEnded(passTimeMillis);
            }
        } finally {
            progress.passFinished(recorderIndex);
        }
    }

    private void run() {
        while (true) {
            boolean stopping = thread.isStopping();
            long start = System.nanoTime();
            int read = dispatchRing.drain(this);
            busyTime.add(System.nanoTime() - start);
            if (read == 0 && stopping) {
                return;
            }
            idleStrategy.idle(read);
        }
    }
}
