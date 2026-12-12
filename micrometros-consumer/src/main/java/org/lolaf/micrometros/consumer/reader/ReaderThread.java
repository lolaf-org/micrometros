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
package org.lolaf.micrometros.consumer.reader;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import lombok.Value;
import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.lolaf.micrometros.consumer.session.ConsumedSession;
import org.lolaf.micrometros.consumer.session.Recording;
import org.lolaf.micrometros.consumer.session.SessionDiscovery;
import org.lolaf.micrometros.consumer.threading.StoppableThread;
import org.lolaf.micrometros.consumer.threading.TimeCounter;

/**
 * The consumer's thread that drains the rings of every session it has taken up, and alone touches them. It hands
 * what it reads to the recording, which records it on this thread or dispatches it to recorder threads. When it
 * looks for new sessions it also looks for ended ones, which it drains a last time, then has closed and deleted.
 */
@Slf4j
public final class ReaderThread {

    private final SessionDiscovery discovery;
    private final Recording recording;
    private final IdleStrategy idleStrategy;
    private final long discoveryIntervalNanos;
    private final Clock clock;
    private final List<ConsumedSession> sessions;
    private final Queue<RetiredSession> retiredSessions;
    private final SessionCloser sessionCloser;
    private final AtomicInteger sessionCount;
    private final TimeCounter busyTime;
    private final StoppableThread thread;
    private volatile boolean failed;
    private long endedPasses;

    public ReaderThread(
            SessionDiscovery discovery,
            Recording recording,
            IdleStrategy idleStrategy,
            Duration discoveryInterval,
            MeterRegistry healthRegistry,
            Clock clock) {
        this.discovery = discovery;
        this.recording = recording;
        this.idleStrategy = idleStrategy;
        this.discoveryIntervalNanos = discoveryInterval.toNanos();
        this.clock = clock;
        this.sessions = new ArrayList<>();
        this.retiredSessions = new ArrayDeque<>();
        this.sessionCloser = new SessionCloser();
        this.sessionCount = new AtomicInteger();
        this.busyTime = new TimeCounter(healthRegistry, "micrometros.consumer.reader.busy",
                "Time the reader thread spent draining rather than waiting: near one second per second, it cannot"
                        + " keep up");
        this.thread = new StoppableThread("micrometros-reader", this::run, this::fail);
        this.failed = false;
        this.endedPasses = 0;
        Gauge.builder("micrometros.consumer.sessions", sessionCount, AtomicInteger::get)
                .description("Producer sessions being consumed")
                .register(healthRegistry);
    }

    public void start() {
        recording.start();
        thread.start();
    }

    public boolean isRunning() {
        return !failed && thread.isAlive() && recording.isRunning();
    }

    public int sessionCount() {
        return sessionCount.get();
    }

    /**
     * Returns once everything the producers have recorded so far is recorded and every session closed.
     */
    public void stop() {
        thread.stop();
    }

    private void run() {
        long nextDiscovery = System.nanoTime();
        while (!thread.isStopping()) {
            long passStart = System.nanoTime();
            long blockedBefore = recording.blockedNanos();
            boolean discoveryPass = passStart - nextDiscovery >= 0;
            if (discoveryPass) {
                nextDiscovery = passStart + discoveryIntervalNanos;
            }
            int read = pass(discoveryPass);
            long blocked = recording.blockedNanos() - blockedBefore;
            busyTime.add(System.nanoTime() - passStart - blocked);
            idleStrategy.idle(read);
        }
        lastPass();
        releaseSessions();
    }

    /**
     * On the failed thread. Another consumer can then take up the sessions, one of this JVM included.
     */
    private void fail(Throwable failure) {
        failed = true;
        log.error("Micrometros consumes nothing any more: its reader thread failed", failure);
        releaseSessions();
    }

    private void releaseSessions() {
        recording.stop();
        closeSessions();
    }

    /**
     * New sessions are taken up once the pass has ended: their clock would otherwise be at the time of a pass that
     * read none of their samples.
     */
    private int pass(boolean discoveryPass) {
        long now = clock.wallTime();
        int read = drainSessions(now, discoveryPass);
        recording.passEnded(now);
        endedPasses++;
        if (discoveryPass) {
            takeUpNewSessions();
        }
        closeRetiredSessions();
        return read;
    }

    /**
     * New sessions are taken up before the rings are read: a producer of this JVM may have started since the last
     * discovery, and stopped.
     */
    private void lastPass() {
        takeUpNewSessions();
        long now = clock.wallTime();
        drainSessions(now, true);
        recording.passEnded(now);
    }

    private void takeUpNewSessions() {
        for (ConsumedSession session : discovery.takeUpNewSessions()) {
            recording.sessionTakenUp(session.target());
            sessions.add(session);
        }
        sessionCount.set(sessions.size());
    }

    private int drainSessions(long now, boolean lookForEnds) {
        int read = 0;
        int index = 0;
        while (index < sessions.size()) {
            ConsumedSession session = sessions.get(index);
            boolean over;
            try {
                read += session.drainPass(now, lookForEnds);
                over = session.isReadToItsEnd();
            } catch (RuntimeException e) {
                log.error("Micrometros stops consuming {}", session.directory(), e);
                over = true;
            }
            if (over) {
                sessions.remove(index);
                retire(session);
            } else {
                index++;
            }
        }
        return read;
    }

    private void retire(ConsumedSession session) {
        if (session.isReadToItsEnd()) {
            logEnd(session);
        }
        sessionCount.set(sessions.size());
        recording.sessionRetired(session.target());
        session.removeHealthMeters();
        retiredSessions.add(new RetiredSession(session, endedPasses));
    }

    private static void logEnd(ConsumedSession session) {
        if (session.filesDeleted()) {
            log.error("Micrometros stops consuming {}: its files were deleted, by neither its producer nor a consumer."
                    + " If the producer still runs, start it again for its metrics to be exported", session.directory());
        } else if (session.producerClosed()) {
            log.info("Micrometros consumed {} to its end: its producer closed", session.directory());
        } else {
            log.warn("Micrometros consumed {} to its end: its producer stopped without closing",
                    session.directory());
        }
    }

    private void closeRetiredSessions() {
        while (!retiredSessions.isEmpty()
                && recording.progress().passesFinishedByAll() > retiredSessions.element().pass()) {
            sessionCloser.close(retiredSessions.remove().session());
        }
    }

    private void closeSessions() {
        for (ConsumedSession session : sessions) {
            session.removeHealthMeters();
            sessionCloser.close(session);
        }
        for (RetiredSession retired : retiredSessions) {
            sessionCloser.close(retired.session());
        }
        sessionCloser.await();
        sessions.clear();
        retiredSessions.clear();
        sessionCount.set(0);
    }

    @Value
    private static class RetiredSession {

        ConsumedSession session;

        long pass;
    }
}
