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
package org.lolaf.micrometros.core.catalog;

import static org.lolaf.micrometros.core.catalog.CatalogLayout.KIND_OFFSET;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.METER_ADDED;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.METER_INDEX_OFFSET;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.METER_REMOVED;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.NEXT_SEGMENT;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.NEXT_SEGMENT_LENGTH;
import static org.lolaf.micrometros.core.catalog.CatalogLayout.PAYLOAD_OFFSET;
import static org.lolaf.micrometros.core.memory.NativeMemory.INTS;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.PayloadWriter;

/**
 * The log of the meters of a session, for the producer that writes it: every meter added, every meter removed,
 * in order. It grows without limit, one segment file after the other.
 */
public final class Catalog {

    private final MemoryProvider memory;
    private final int segmentSize;
    private final PayloadWriter payload;
    private ByteBuffer segment;
    private int segmentIndex;
    private int eventOffset;
    private int nextMeterIndex;

    private Catalog(MemoryProvider memory, int segmentSize) {
        this.memory = memory;
        this.segmentSize = segmentSize;
        this.payload = new PayloadWriter();
        this.segment = createSegment(0);
        this.segmentIndex = 0;
        this.eventOffset = FileHeader.SIZE;
        this.nextMeterIndex = 0;
    }

    /**
     * @param segmentSize the bytes of each segment file, a multiple of 8
     */
    public static Catalog create(MemoryProvider memory, int segmentSize) {
        if (segmentSize < CatalogLayout.MIN_SEGMENT_SIZE || segmentSize % Long.BYTES != 0) {
            throw new IllegalArgumentException("A catalog segment must be a multiple of 8 bytes, "
                    + CatalogLayout.MIN_SEGMENT_SIZE + " or more, not " + segmentSize);
        }
        return new Catalog(memory, segmentSize);
    }

    /**
     * The meter is in the catalog when this returns, so a sample carrying its index always finds it there.
     *
     * @return the meter index, never given again in this session
     * @throws IllegalArgumentException if the definition is larger than a segment
     * @throws UncheckedIOException     if a segment is needed and cannot be created; the catalog stays usable
     */
    public synchronized int add(MeterDefinition definition) {
        payload.reset();
        MeterDefinitionCodec.write(definition, payload);
        append(METER_ADDED, nextMeterIndex);
        return nextMeterIndex++;
    }

    /**
     * @throws UncheckedIOException if a segment is needed and cannot be created; the catalog stays usable
     */
    public synchronized void remove(int meterIndex) {
        if (meterIndex < 0 || meterIndex >= nextMeterIndex) {
            throw new IllegalArgumentException("No meter was given the index " + meterIndex);
        }
        payload.reset();
        append(METER_REMOVED, meterIndex);
    }

    private void append(int kind, int meterIndex) {
        int length = CatalogLayout.eventLength(payload.length());
        if (length > segmentSize - FileHeader.SIZE - NEXT_SEGMENT_LENGTH) {
            throw new IllegalArgumentException(
                    "An event of " + length + " bytes does not fit in a catalog segment of " + segmentSize);
        }
        if (eventOffset + length > segmentSize - NEXT_SEGMENT_LENGTH) {
            continueInNextSegment();
        }
        INTS.set(segment, eventOffset + KIND_OFFSET, kind);
        INTS.set(segment, eventOffset + METER_INDEX_OFFSET, meterIndex);
        payload.copyTo(segment, eventOffset + PAYLOAD_OFFSET);
        INTS.setRelease(segment, eventOffset, length);
        eventOffset += length;
    }

    private void continueInNextSegment() {
        ByteBuffer nextSegment = createSegment(segmentIndex + 1);
        INTS.set(segment, eventOffset + KIND_OFFSET, NEXT_SEGMENT);
        INTS.setRelease(segment, eventOffset, NEXT_SEGMENT_LENGTH);
        segment = nextSegment;
        segmentIndex++;
        eventOffset = FileHeader.SIZE;
    }

    private ByteBuffer createSegment(int index) {
        ByteBuffer created = memory.create(CatalogLayout.fileName(index), segmentSize);
        FileHeader.write(created, FileKind.CATALOG);
        return created;
    }
}
