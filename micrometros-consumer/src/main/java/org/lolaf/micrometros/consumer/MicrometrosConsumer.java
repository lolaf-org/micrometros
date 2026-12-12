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
package org.lolaf.micrometros.consumer;

import java.time.Duration;
import java.util.Map;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;

import org.lolaf.micrometros.consumer.exporting.Exporters;
import org.lolaf.micrometros.consumer.reader.ReaderThread;
import org.lolaf.micrometros.consumer.recording.DirectRecording;
import org.lolaf.micrometros.consumer.recording.DispatchRecording;
import org.lolaf.micrometros.consumer.session.Recording;
import org.lolaf.micrometros.consumer.session.SessionDiscovery;
import org.lolaf.micrometros.consumer.snapshot.SnapshotScheduler;

/**
 * Reads what the producers of a root directory record and feeds it to ordinary Micrometer registries, one per
 * producer session, which export it as they are configured to. It runs in a producer's JVM or in a process of its
 * own, the same way.
 */
public final class MicrometrosConsumer implements AutoCloseable {

    private final SnapshotScheduler snapshotScheduler;
    private final ReaderThread readerThread;

    /**
     * With several exporters, each for the applications {@link ConsumerSettings#applicationsByExporter()} gives it.
     *
     * @param exporters      by name; the first that matches an application exports it
     * @param healthRegistry where the consumer reports its own metrics: lost and expired samples, lag, busy time
     */
    public MicrometrosConsumer(
            ConsumerSettings settings, Map<String, RegistryFactory> exporters, MeterRegistry healthRegistry) {
        this(settings, new Exporters(exporters, settings.applicationsByExporter())::create, healthRegistry);
    }

    /**
     * With one exporter, for every application.
     *
     * @param healthRegistry where the consumer reports its own metrics: lost and expired samples, lag, busy time
     */
    public MicrometrosConsumer(
            ConsumerSettings settings, RegistryFactory registryFactory, MeterRegistry healthRegistry) {
        this(settings, registryFactory, healthRegistry, Clock.SYSTEM);
    }

    /**
     * @param clock what the samples' times are compared with, so the producers' clock
     * @throws IllegalArgumentException if a setting is out of range
     */
    public MicrometrosConsumer(
            ConsumerSettings settings, RegistryFactory registryFactory, MeterRegistry healthRegistry, Clock clock) {
        requirePositive("maxSampleAge", settings.maxSampleAge());
        requirePositive("sessionDiscoveryInterval", settings.sessionDiscoveryInterval());
        if (settings.recorders() < 1) {
            throw new IllegalArgumentException("At least one recorder is needed, not " + settings.recorders());
        }
        this.snapshotScheduler = new SnapshotScheduler();
        Recording recording = recording(settings, healthRegistry);
        SessionDiscovery discovery = new SessionDiscovery(settings.rootDirectory(), settings.maxSampleAge(),
                registryFactory, healthRegistry, recording, snapshotScheduler, clock);
        this.readerThread = new ReaderThread(discovery, recording, settings.idleStrategy().get(),
                settings.sessionDiscoveryInterval(), healthRegistry, clock);
    }

    public void start() {
        readerThread.start();
    }

    /**
     * @return false once it is closed, or a thread of it failed: no application is read properly any more
     */
    public boolean isRunning() {
        return readerThread.isRunning();
    }

    /**
     * @return the producer sessions being consumed
     */
    public int sessionCount() {
        return readerThread.sessionCount();
    }

    /**
     * Reads what the producers have recorded so far, then closes every target registry, which publishes what it
     * holds. In a producer's JVM, close the producer's registry first.
     */
    @Override
    public void close() {
        readerThread.stop();
        snapshotScheduler.close();
    }

    private static Recording recording(ConsumerSettings settings, MeterRegistry healthRegistry) {
        if (settings.recorders() == 1) {
            return new DirectRecording();
        }
        return new DispatchRecording(
                settings.recorders(), settings.dispatchRingCapacity(), settings.idleStrategy(), healthRegistry);
    }

    private static void requirePositive(String name, Duration duration) {
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException(name + " must be positive, not " + duration);
        }
    }
}
