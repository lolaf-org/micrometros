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
package org.lolaf.micrometros.core.session;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.catalog.Catalog;
import org.lolaf.micrometros.core.counter.CounterRows;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.polled.PolledRows;
import org.lolaf.micrometros.core.ring.RingSet;
import org.lolaf.micrometros.core.snapshot.SnapshotRows;

/**
 * One run of a producer, for the producer: its directory under the root directory and the files in it. It holds
 * the producer lock until closed, so that a consumer knows when the producer is gone, however it goes.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Session implements AutoCloseable {

    private static final String UNSAFE_IN_A_FILE_NAME = "[^A-Za-z0-9._-]";

    private final Path directory;
    private final SessionFile file;
    private final RingSet rings;
    private final Catalog catalog;
    private final CounterRows counterRows;
    private final PolledRows polledRows;
    private final SnapshotRows snapshotRows;

    @Getter(AccessLevel.NONE)
    private final SessionLock producerLock;

    /**
     * The session file is written last and says open only once whole, so a consumer never takes up half a
     * session.
     *
     * @param startTimeMillis since the epoch: the origin of the samples' times
     * @throws UncheckedIOException     if the directory or a file cannot be created; nothing is left behind
     * @throws IllegalArgumentException if the settings give the rings, the catalog or the counters impossible
     *                                  dimensions; nothing is left behind
     */
    public static Session create(SessionSettings settings, long startTimeMillis) {
        long pid = ProcessHandle.current().pid();
        Path directory = createDirectory(settings, pid, startTimeMillis);
        SessionLock producerLock = null;
        try {
            producerLock = SessionLock.createLocked(directory.resolve(SessionDirectories.PRODUCER_LOCK));
            MemoryProvider memory = new MappedFileMemoryProvider(directory);
            RingSet rings = RingSet.create(
                    memory, settings.ringCount(), settings.ringCapacity(), settings.fullRingPolicy());
            Catalog catalog = Catalog.create(memory, settings.catalogSegmentSize());
            CounterRows counterRows =
                    new CounterRows(memory, settings.ringCount(), settings.counterRowsPerSegment());
            SessionFile file = SessionFile.create(memory, settings, startTimeMillis, pid);
            return new Session(directory, file, rings, catalog, counterRows, new PolledRows(memory),
                    new SnapshotRows(memory), producerLock);
        } catch (RuntimeException e) {
            deleteAfterFailure(directory, producerLock, e);
            throw e;
        }
    }

    /**
     * Leaves the closing mark, then releases the producer lock: the consumer drains what is left and deletes the
     * session.
     */
    @Override
    public void close() {
        file.markClosed();
        producerLock.close();
    }

    private static synchronized Path createDirectory(SessionSettings settings, long pid, long startTimeMillis) {
        ProducerIdentity identity = settings.identity();
        String name = String.join("-", identity.applicationName(), identity.instanceName(), Long.toString(pid),
                Long.toString(startTimeMillis)).replaceAll(UNSAFE_IN_A_FILE_NAME, "_");
        try {
            Files.createDirectories(settings.rootDirectory());
            Path directory = settings.rootDirectory().resolve(name);
            for (int sameMillisecond = 2; Files.exists(directory); sameMillisecond++) {
                directory = settings.rootDirectory().resolve(name + "-" + sameMillisecond);
            }
            return Files.createDirectory(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create a session in " + settings.rootDirectory(), e);
        }
    }

    private static void deleteAfterFailure(Path directory, SessionLock producerLock, RuntimeException cause) {
        try {
            SessionDirectories.delete(directory);
        } catch (UncheckedIOException e) {
            cause.addSuppressed(e);
        } finally {
            if (producerLock != null) {
                producerLock.close();
            }
        }
    }
}
