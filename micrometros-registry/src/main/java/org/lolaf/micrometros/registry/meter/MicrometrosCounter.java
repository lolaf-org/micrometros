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
package org.lolaf.micrometros.registry.meter;

import io.micrometer.core.instrument.AbstractMeter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;

import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.registry.ring.RingAssignments;

/**
 * A counter each thread adds to in a cell of its own, so that incrementing never contends. Unlike the timers it
 * reads its real total, which costs the increments nothing.
 */
public final class MicrometrosCounter extends AbstractMeter implements Counter, IndexedMeter {

    private final int meterIndex;
    private final RingAssignments rings;
    private final CounterRow row;

    MicrometrosCounter(Meter.Id id, int meterIndex, RingAssignments rings, CounterRow row) {
        super(id);
        this.meterIndex = meterIndex;
        this.rings = rings;
        this.row = row;
    }

    @Override
    public int meterIndex() {
        return meterIndex;
    }

    @Override
    public void increment(double amount) {
        rings.ofCurrentThread().add(row, amount);
    }

    @Override
    public double count() {
        return row.sum();
    }
}
