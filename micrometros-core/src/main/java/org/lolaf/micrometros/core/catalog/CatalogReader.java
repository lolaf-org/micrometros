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
import static org.lolaf.micrometros.core.catalog.CatalogLayout.PAYLOAD_OFFSET;
import static org.lolaf.micrometros.core.memory.NativeMemory.INTS;

import java.nio.ByteBuffer;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.PayloadReader;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The log of the meters of a session, for the consumer that replays it, from its first event: a restarted
 * consumer builds its meters again from nothing. For one thread.
 */
public final class CatalogReader {

    private final MemoryProvider memory;
    private ByteBuffer segment;
    private int segmentIndex;
    private int eventOffset;

    private CatalogReader(MemoryProvider memory) {
        this.memory = memory;
        this.segment = openSegment(0);
        this.segmentIndex = 0;
        this.eventOffset = FileHeader.SIZE;
    }

    /**
     * @throws UnsupportedFormatException if the session's catalog is not one this version reads
     */
    public static CatalogReader open(MemoryProvider memory) {
        return new CatalogReader(memory);
    }

    /**
     * Hands over the events written since the last call.
     *
     * @return the number of events handed over
     */
    public int read(CatalogHandler handler) {
        int events = 0;
        int length = committedLength();
        while (length != 0) {
            int kind = (int) INTS.get(segment, eventOffset + KIND_OFFSET);
            if (kind == NEXT_SEGMENT) {
                segment = openSegment(segmentIndex + 1);
                segmentIndex++;
                eventOffset = FileHeader.SIZE;
            } else {
                handOver(kind, length, handler);
                eventOffset += length;
                events++;
            }
            length = committedLength();
        }
        return events;
    }

    private int committedLength() {
        int length = (int) INTS.getAcquire(segment, eventOffset);
        if (length < 0 || length % Long.BYTES != 0 || eventOffset + length > segment.capacity()) {
            throw new UnsupportedFormatException("An event of " + length + " bytes at " + eventOffset + " of "
                    + CatalogLayout.fileName(segmentIndex) + " is not one a producer writes");
        }
        return length;
    }

    private void handOver(int kind, int length, CatalogHandler handler) {
        int meterIndex = (int) INTS.get(segment, eventOffset + METER_INDEX_OFFSET);
        if (kind == METER_ADDED) {
            PayloadReader payload = new PayloadReader(segment, eventOffset + PAYLOAD_OFFSET, length - PAYLOAD_OFFSET);
            handler.meterAdded(meterIndex, MeterDefinitionCodec.read(payload));
        } else if (kind == METER_REMOVED) {
            handler.meterRemoved(meterIndex);
        } else {
            throw new UnsupportedFormatException("Unknown catalog event kind " + kind);
        }
    }

    private ByteBuffer openSegment(int index) {
        ByteBuffer opened = memory.open(CatalogLayout.fileName(index));
        FileHeader.verify(opened, FileKind.CATALOG);
        return opened;
    }
}
