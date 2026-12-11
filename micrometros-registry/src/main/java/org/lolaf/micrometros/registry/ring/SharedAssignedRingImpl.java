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
package org.lolaf.micrometros.registry.ring;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.core.ring.SharedRing;

/**
 * The ring of the threads that found no ring left, which they share, so their counter cell is added to atomically.
 */
@RequiredArgsConstructor
final class SharedAssignedRingImpl implements AssignedRing {

    private final SharedRing ring;
    private final int ringIndex;

    @Override
    public void write(int meterIndex, int sampleTime, long value) {
        ring.write(meterIndex, sampleTime, value);
    }

    @Override
    public void add(CounterRow row, double amount) {
        row.addAtomically(ringIndex, amount);
    }
}
