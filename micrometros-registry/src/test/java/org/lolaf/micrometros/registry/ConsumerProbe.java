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
package org.lolaf.micrometros.registry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Value;

import org.lolaf.micrometros.core.catalog.CatalogHandler;
import org.lolaf.micrometros.core.catalog.CatalogReader;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.counter.CounterRowsReader;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.polled.PolledRowsReader;
import org.lolaf.micrometros.core.ring.RingSetReader;
import org.lolaf.micrometros.core.session.SessionFile;
import org.lolaf.micrometros.core.snapshot.MeterSnapshot;
import org.lolaf.micrometros.core.snapshot.SnapshotRowsWriter;

/**
 * Reads the one session of a root directory through its own mappings, as a consumer does.
 */
public final class ConsumerProbe implements CatalogHandler {

    @Getter
    private final Path directory;

    @Getter
    private final SessionFile file;

    private final RingSetReader rings;

    private final CatalogReader catalog;

    private final CounterRowsReader counterRows;

    private final PolledRowsReader polledRows;

    private final SnapshotRowsWriter snapshotRows;

    private final Map<Integer, MeterDefinition> added;

    private final List<Integer> removed;

    public ConsumerProbe(Path rootDirectory) {
        this.directory = onlySessionOf(rootDirectory);
        MemoryProvider memory = new MappedFileMemoryProvider(directory);
        this.file = SessionFile.openIfReady(memory).orElseThrow();
        this.rings =
                RingSetReader.open(memory, file.ringCount(), file.ringCapacity(), file.fullRingPolicy());
        this.catalog = CatalogReader.open(memory);
        this.counterRows = new CounterRowsReader(memory, file.ringCount());
        this.polledRows = new PolledRowsReader(memory);
        this.snapshotRows = new SnapshotRowsWriter(memory);
        this.added = new LinkedHashMap<>();
        this.removed = new ArrayList<>();
    }

    public List<Sample> drain() {
        List<Sample> samples = new ArrayList<>();
        for (int ring = 0; ring < rings.ringCount(); ring++) {
            int ringIndex = ring;
            rings.reader(ring).drain((meterIndex, sampleTime, value) ->
                    samples.add(new Sample(ringIndex, meterIndex, sampleTime, value)));
        }
        return samples;
    }

    public long droppedSamples() {
        long dropped = 0;
        for (int ring = 0; ring < rings.ringCount(); ring++) {
            dropped += rings.reader(ring).droppedSamples();
        }
        return dropped;
    }

    public Map<Integer, MeterDefinition> added() {
        catalog.read(this);
        return added;
    }

    public List<Integer> removed() {
        catalog.read(this);
        return removed;
    }

    public double counter(int meterIndex) {
        return counterRows.row(added().get(meterIndex).counterRowIndex()).sum();
    }

    public PolledRow polled(int meterIndex) {
        return polledRows.row(added().get(meterIndex).polledRowIndex());
    }

    public void writeSnapshot(int meterIndex, MeterSnapshot snapshot) {
        snapshotRows.row(added().get(meterIndex).snapshotRowIndex(), snapshot.percentileValues().length)
                .write(snapshot);
    }

    @Override
    public void meterAdded(int meterIndex, MeterDefinition definition) {
        added.put(meterIndex, definition);
    }

    @Override
    public void meterRemoved(int meterIndex) {
        removed.add(meterIndex);
    }

    private static Path onlySessionOf(Path rootDirectory) {
        try (Stream<Path> sessions = Files.list(rootDirectory)) {
            List<Path> directories = sessions.collect(Collectors.toList());
            if (directories.size() != 1) {
                throw new IllegalStateException("Expected one session in " + rootDirectory + ": " + directories);
            }
            return directories.get(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Value
    public static class Sample {

        int ringIndex;

        int meterIndex;

        int sampleTime;

        long value;
    }
}
