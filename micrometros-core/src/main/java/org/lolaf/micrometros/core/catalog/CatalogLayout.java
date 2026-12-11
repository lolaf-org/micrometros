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

import static org.lolaf.micrometros.core.memory.NativeMemory.CACHE_LINE;

import lombok.experimental.UtilityClass;

/**
 * Where everything is in a catalog segment: the file header, then events one after the other, each starting on
 * a multiple of 8 bytes with its length. A length of zero is where the events end for now.
 */
@UtilityClass
class CatalogLayout {

    static final int MIN_SEGMENT_SIZE = 2 * CACHE_LINE;
    static final int KIND_OFFSET = 4;
    static final int METER_INDEX_OFFSET = 8;
    static final int PAYLOAD_OFFSET = 12;
    static final int METER_ADDED = 1;
    static final int METER_REMOVED = 2;
    static final int NEXT_SEGMENT = 3;
    /**
     * A segment always keeps this room free, so that it can say the events go on in the next one.
     */
    static final int NEXT_SEGMENT_LENGTH = 8;
    private static final String FILE_NAME_PREFIX = "catalog-";
    private static final int EVENT_ALIGNMENT = 8;

    static String fileName(int segmentIndex) {
        return FILE_NAME_PREFIX + segmentIndex;
    }

    static int eventLength(int payloadLength) {
        return (PAYLOAD_OFFSET + payloadLength + EVENT_ALIGNMENT - 1) & -EVENT_ALIGNMENT;
    }
}
