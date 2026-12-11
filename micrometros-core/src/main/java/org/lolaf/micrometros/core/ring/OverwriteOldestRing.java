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
package org.lolaf.micrometros.core.ring;

import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;

/**
 * A ring whose writer never looks at the reader: when it is full, the new sample takes the place of the oldest.
 * The reader finds out afterwards that it was lapped.
 */
final class OverwriteOldestRing extends SingleWriterRing {

    OverwriteOldestRing(ByteBuffer buffer, int capacity) {
        super(buffer, capacity);
    }

    @Override
    public void write(int meterIndex, int sampleTime, long value) {
        append(meterIndex, sampleTime, value);
        // The reader tells an overwritten sample by the write position: the next write must not overtake it.
        VarHandle.storeStoreFence();
    }

    @Override
    public boolean hasRoom() {
        return true;
    }
}
