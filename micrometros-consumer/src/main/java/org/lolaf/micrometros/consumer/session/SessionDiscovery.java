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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.consumer.meter.TargetMeters;
import org.lolaf.micrometros.consumer.snapshot.SessionSnapshots;
import org.lolaf.micrometros.consumer.snapshot.SnapshotScheduler;
import org.lolaf.micrometros.core.catalog.CatalogReader;
import org.lolaf.micrometros.core.counter.CounterRowsReader;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.polled.PolledRowsReader;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.core.session.SessionFile;
import org.lolaf.micrometros.core.session.SessionLock;
import org.lolaf.micrometros.core.snapshot.SnapshotRowsWriter;

/**
 * Finds the sessions of the root directory not taken up yet. A session another consumer holds, or whose producer
 * is still creating it, is left for a later search; one whose producer died while creating it is deleted; one that
 * cannot be consumed is logged once and never tried again, as with an exporter whose jar lacks a class. One whose files
 * cannot be opened is logged once and tried again: it may be for lack of file descriptors, which does not last.
 */
@Slf4j
public final class SessionDiscovery {

    private final Path rootDirectory;
    private final long maxSampleAgeMillis;
    private final RegistryFactory registryFactory;
    private final MeterRegistry healthRegistry;
    private final Recording recording;
    private final SnapshotScheduler snapshotScheduler;
    private final Clock clock;
    private final Set<Path> takenUpOrRefused;
    private final Set<Path> notOpened;
    private int nextSessionNumber;

    public SessionDiscovery(
            Path rootDirectory,
            Duration maxSampleAge,
            RegistryFactory registryFactory,
            MeterRegistry healthRegistry,
            Recording recording,
            SnapshotScheduler snapshotScheduler,
            Clock clock) {
        this.rootDirectory = rootDirectory;
        this.maxSampleAgeMillis = maxSampleAge.toMillis();
        this.registryFactory = registryFactory;
        this.healthRegistry = healthRegistry;
        this.recording = recording;
        this.snapshotScheduler = snapshotScheduler;
        this.clock = clock;
        this.takenUpOrRefused = new HashSet<>();
        this.notOpened = new HashSet<>();
        this.nextSessionNumber = 0;
    }

    /**
     * @return the sessions found since the last call, taken up
     */
    public List<ConsumedSession> takeUpNewSessions() {
        List<ConsumedSession> takenUp = new ArrayList<>();
        for (Path directory : newDirectories()) {
            takeUp(directory).ifPresent(takenUp::add);
        }
        return takenUp;
    }

    private List<Path> newDirectories() {
        List<Path> directories;
        try {
            directories = new ArrayList<>(SessionDirectories.list(rootDirectory));
        } catch (UncheckedIOException e) {
            log.warn("Micrometros cannot list the sessions of {}", rootDirectory, e);
            return Collections.emptyList();
        }
        takenUpOrRefused.retainAll(directories);
        notOpened.retainAll(directories);
        directories.removeAll(takenUpOrRefused);
        return directories;
    }

    private Optional<ConsumedSession> takeUp(Path directory) {
        try {
            Optional<ConsumedSession> session =
                    SessionLock.tryAcquireOrCreate(directory.resolve(SessionDirectories.CONSUMER_LOCK))
                            .flatMap(consumerLock -> takeUp(directory, consumerLock));
            if (session.isPresent()) {
                takenUpOrRefused.add(directory);
                log.info("Micrometros consumes {}", directory);
            }
            return session;
        } catch (UncheckedIOException e) {
            if (notOpened.add(directory)) {
                log.error("Micrometros cannot open {} for now, and tries again", directory, e);
            }
            return Optional.empty();
        } catch (RuntimeException | LinkageError e) {
            takenUpOrRefused.add(directory);
            log.error("Micrometros cannot consume {}", directory, e);
            return Optional.empty();
        }
    }

    /**
     * The consumer lock is taken before any file is read, so that a producer deleting a dead session never
     * deletes it under a consumer.
     */
    private Optional<ConsumedSession> takeUp(Path directory, SessionLock consumerLock) {
        Optional<ConsumedSession> session = Optional.empty();
        try {
            MemoryProvider memory = new MappedFileMemoryProvider(directory);
            session = SessionFile.openIfReady(memory).map(file -> open(directory, memory, file, consumerLock));
            if (session.isEmpty()) {
                deleteIfProducerDied(directory, memory);
            }
            return session;
        } finally {
            if (session.isEmpty()) {
                consumerLock.close();
            }
        }
    }

    /**
     * The target registry is asked for once every file is open, so that a session whose files cannot be read leaves
     * none behind.
     */
    private ConsumedSession open(Path directory, MemoryProvider memory, SessionFile file, SessionLock consumerLock) {
        RingSetReader rings =
                RingSetReader.open(memory, file.ringCount(), file.ringCapacity(), file.fullRingPolicy());
        CatalogReader catalog = CatalogReader.open(memory);
        CounterRowsReader counterRows = new CounterRowsReader(memory, file.ringCount());
        PolledRowsReader polledRows = new PolledRowsReader(memory);
        SessionSnapshots snapshots =
                new SessionSnapshots(directory, new SnapshotRowsWriter(memory), file.snapshotInterval());
        SampleClock sampleClock = new SampleClock(
                Math.max(file.startTimeMillis(), clock.wallTime() - maxSampleAgeMillis),
                recording.progress().recorderCount());
        MeterRegistry targetRegistry = createRegistry(file.identity(), sampleClock);
        SessionTarget target = new SessionTarget(nextSessionNumber++, directory, file.startTimeMillis(),
                new TargetMeters(targetRegistry, counterRows, polledRows), snapshots, sampleClock,
                recording.progress().recorderCount());
        SessionDrain drain =
                new SessionDrain(catalog, rings, target, recording, file.startTimeMillis(), maxSampleAgeMillis);
        SessionHealth health = new SessionHealth(healthRegistry, directory, file, drain, sampleClock, clock);
        snapshots.start(snapshotScheduler);
        return new ConsumedSession(directory, file, consumerLock, drain, target, health);
    }

    /**
     * A factory that fails is not called again, whatever it throws: it may leave something behind each time.
     */
    private MeterRegistry createRegistry(ProducerIdentity identity, Clock sampleClock) {
        try {
            return registryFactory.create(identity, sampleClock);
        } catch (UncheckedIOException e) {
            throw new IllegalStateException("The registry of " + identity.applicationName() + " cannot be created", e);
        }
    }

    /**
     * The session file is looked for again once the producer is known to be gone: it may have finished creating its
     * session, and closed it, since it was looked for.
     */
    private static void deleteIfProducerDied(Path directory, MemoryProvider memory) {
        Optional<SessionLock> producerLock =
                SessionLock.tryAcquire(directory.resolve(SessionDirectories.PRODUCER_LOCK));
        if (producerLock.isEmpty()) {
            return;
        }
        try (SessionLock heldProducerLock = producerLock.get()) {
            if (SessionFile.openIfReady(memory).isEmpty()) {
                SessionDirectories.delete(directory);
                log.info("Micrometros deleted {}: its producer died while creating it", directory);
            }
        }
    }
}
