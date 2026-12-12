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
package org.lolaf.micrometros.registry.polling;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Iterator;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntFunction;

import io.micrometer.core.instrument.Meter;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.catalog.Catalog;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.polled.PolledRows;

/**
 * Polls the meters whose values the application computes when asked, since the consumer cannot call it. One thread,
 * started with the first such meter, calls the application's functions, and no lock is held meanwhile: one that
 * blocks delays the other polled meters, never the application.
 */
@Slf4j
public final class MeterPoller implements AutoCloseable {

    private static final String THREAD_NAME = "micrometros-poller";
    private static final long CLOSING_WAIT_MILLIS = TimeUnit.SECONDS.toMillis(5);

    private final Catalog catalog;
    private final PolledRows rows;
    private final long pollingIntervalNanos;
    private final Queue<PolledMeter> meters;
    private Thread thread;
    private volatile boolean running;
    private boolean catalogFailureLogged;

    /**
     * @param pollingInterval how long the thread sleeps between two passes over the meters, positive
     */
    public MeterPoller(Catalog catalog, PolledRows rows, Duration pollingInterval) {
        this.catalog = catalog;
        this.rows = rows;
        this.pollingIntervalNanos = pollingInterval.toNanos();
        this.meters = new ConcurrentLinkedQueue<>();
        this.thread = null;
        this.running = true;
        this.catalogFailureLogged = false;
    }

    /**
     * The meter is first polled, and the consumer told of it, at the next pass: the application may still be
     * building the object its function reads.
     *
     * @param definitionByRowIndex what the catalog says of the meter, given the index of its row
     */
    public void add(Meter meter, IntFunction<MeterDefinition> definitionByRowIndex, PolledValues values) {
        meters.add(new PolledMeter(meter, definitionByRowIndex, values));
        startThread();
    }

    /**
     * The consumer is told at the next pass. Ignores a meter that is not polled.
     */
    public void remove(Meter meter) {
        for (PolledMeter polled : meters) {
            if (polled.meter() == meter) {
                polled.markRemoved();
                return;
            }
        }
    }

    /**
     * Polls the meters a last time, then stops the thread. Gives up waiting if a function of the application blocks.
     */
    @Override
    public void close() {
        running = false;
        Thread stopping = startedThread();
        if (stopping == null) {
            return;
        }
        LockSupport.unpark(stopping);
        try {
            stopping.join(CLOSING_WAIT_MILLIS);
            if (stopping.isAlive()) {
                log.warn("Micrometros closes without the last values of its gauges, function meters and "
                        + "long task timers: one of them blocks");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized Thread startedThread() {
        return thread;
    }

    private synchronized void startThread() {
        if (thread == null && running) {
            thread = new Thread(this::run, THREAD_NAME);
            thread.setDaemon(true);
            thread.start();
        }
    }

    private void run() {
        while (running) {
            LockSupport.parkNanos(pollingIntervalNanos);
            if (running) {
                pass();
            }
        }
        pass();
    }

    /**
     * A meter removed comes before the one registered again under its name, so the consumer is told in that order.
     */
    private void pass() {
        for (Iterator<PolledMeter> remaining = meters.iterator(); remaining.hasNext();) {
            PolledMeter polled = remaining.next();
            if (polled.isRemoved()) {
                remaining.remove();
                remove(polled);
            } else if (!poll(polled)) {
                remaining.remove();
            }
        }
    }

    private void remove(PolledMeter polled) {
        try {
            polled.removeFrom(catalog);
        } catch (UncheckedIOException e) {
            log.error("Micrometros cannot tell its consumer that the meter {} was removed: it stays exported",
                    polled.meter().getId(), e);
        }
    }

    /**
     * @return whether to go on polling the meter
     */
    private boolean poll(PolledMeter polled) {
        try {
            polled.allocateRow(rows);
            if (readValues(polled)) {
                polled.enterIn(catalog);
            }
            return true;
        } catch (UncheckedIOException | IllegalArgumentException e) {
            logCatalogFailure(polled, e);
            return false;
        }
    }

    private boolean readValues(PolledMeter polled) {
        try {
            polled.poll();
            return true;
        } catch (Exception | LinkageError e) {
            logFunctionFailure(polled, e);
            return false;
        }
    }

    private void logFunctionFailure(PolledMeter polled, Throwable failure) {
        if (polled.markFailed()) {
            log.warn("Micrometros cannot read the meter {}: its function failed, and its last value stays. "
                    + "Its next failures are logged at debug level", polled.meter().getId(), failure);
        } else {
            log.debug("Micrometros cannot read the meter {}: its function failed", polled.meter().getId(), failure);
        }
    }

    private void logCatalogFailure(PolledMeter polled, RuntimeException failure) {
        if (catalogFailureLogged) {
            log.debug("Micrometros cannot enter the meter {} in its catalog: it is not exported",
                    polled.meter().getId(), failure);
        } else {
            catalogFailureLogged = true;
            log.error("Micrometros cannot enter the meter {} in its catalog: it is not exported. "
                    + "The next such failures are logged at debug level", polled.meter().getId(), failure);
        }
    }
}
