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
package org.lolaf.micrometros.consumer.snapshot;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

import io.micrometer.core.instrument.distribution.HistogramSupport;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.snapshot.SnapshotRowsWriter;

/**
 * The meters of one session whose snapshots its producer reads, by meter index. A failure leaves them exported.
 */
@Slf4j
public final class SessionSnapshots {

    private static final double[] NO_PERCENTILES = {};

    private final Path directory;
    private final SnapshotRowsWriter rows;
    private final Duration interval;
    private final Map<Integer, SnapshottedMeter> meters;
    private Future<?> schedule;
    private boolean failureLogged;

    /**
     * @param interval the producer's, zero if it wants no snapshots
     */
    public SessionSnapshots(Path directory, SnapshotRowsWriter rows, Duration interval) {
        this.directory = directory;
        this.rows = rows;
        this.interval = interval;
        this.meters = new ConcurrentHashMap<>();
        this.schedule = null;
        this.failureLogged = false;
    }

    public synchronized void start(SnapshotScheduler scheduler) {
        if (!interval.isZero()) {
            schedule = scheduler.schedule(this::write, interval);
        }
    }

    /**
     * For any recording thread. Does nothing for a meter without a snapshot row.
     */
    public void add(int meterIndex, MeterDefinition definition, HistogramSupport meter) {
        if (definition.snapshotRowIndex() == null) {
            return;
        }
        double[] asked = definition.distribution().percentiles();
        double[] percentiles = asked == null ? NO_PERCENTILES : asked;
        try {
            meters.put(meterIndex, new SnapshottedMeter(
                    meter, percentiles, rows.row(definition.snapshotRowIndex(), percentiles.length)));
        } catch (RuntimeException e) {
            log.error("Micrometros cannot give the statistics of {} back to {}: it is still exported",
                    definition.name(), directory, e);
        }
    }

    /**
     * Its producer goes on reading its last snapshot.
     */
    public void remove(int meterIndex) {
        meters.remove(meterIndex);
    }

    /**
     * Writes the last snapshots, for what was recorded since the previous ones. Once every recording thread is done
     * with the session, and before its target registry closes.
     */
    public synchronized void close() {
        if (schedule != null) {
            schedule.cancel(false);
        }
        write();
        meters.clear();
    }

    private synchronized void write() {
        meters.values().forEach(this::write);
    }

    private void write(SnapshottedMeter meter) {
        try {
            meter.writeSnapshot();
        } catch (RuntimeException | LinkageError e) {
            if (!failureLogged) {
                failureLogged = true;
                log.error("Micrometros cannot compute some statistics for {}. It is not logged again for this session",
                        directory, e);
            }
        }
    }
}
