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
package org.lolaf.micrometros.registry.clock;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;

import io.micrometer.core.instrument.Clock;

/**
 * The system clock, whose wall time is read by a thread at a fixed interval rather than by each caller: far faster
 * to read, late by up to that interval. Durations are measured exactly, the monotonic time being read by the caller.
 */
public final class CachedClock implements Clock, AutoCloseable {

    private static final String THREAD_NAME = "micrometros-clock";

    private final long precisionNanos;
    private final Thread thread;
    private volatile long wallTime;
    private volatile boolean running;

    /**
     * Starts the thread, which runs until {@link #close()}.
     *
     * @param precision how long the thread sleeps between two reads, positive
     */
    public CachedClock(Duration precision) {
        this.precisionNanos = precision.toNanos();
        this.wallTime = SYSTEM.wallTime();
        this.running = true;
        this.thread = new Thread(this::run, THREAD_NAME);
        this.thread.setDaemon(true);
        this.thread.start();
    }

    @Override
    public long wallTime() {
        return wallTime;
    }

    @Override
    public long monotonicTime() {
        return SYSTEM.monotonicTime();
    }

    /**
     * Stops the thread: the wall time no longer moves.
     */
    @Override
    public void close() {
        running = false;
        LockSupport.unpark(thread);
    }

    private void run() {
        while (running) {
            wallTime = SYSTEM.wallTime();
            LockSupport.parkNanos(precisionNanos);
        }
    }
}
