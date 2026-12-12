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
package org.lolaf.micrometros.consumer.meter;

import java.util.List;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;

import org.lolaf.micrometros.core.counter.CounterRow;

/**
 * A counter fed from its cells, which hold the producer's total: it is incremented by what they gained since the
 * last look. A counter has no samples.
 */
public final class TargetCounter implements TargetMeter {

    private final Counter counter;
    private final CounterRow row;
    private double counted;

    TargetCounter(Counter counter, CounterRow row) {
        this.counter = counter;
        this.row = row;
        this.counted = 0;
    }

    @Override
    public List<Meter> meters() {
        return List.of(counter);
    }

    @Override
    public void record(long value) {
        // A counter's increments are in its cells, never in a ring.
    }

    @Override
    public void catchUp() {
        double total = row.sum();
        if (total > counted) {
            counter.increment(total - counted);
            counted = total;
        }
    }
}
