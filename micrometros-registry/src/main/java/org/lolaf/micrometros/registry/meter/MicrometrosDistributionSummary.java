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
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;

import org.lolaf.micrometros.registry.ring.RingAssignments;
import org.lolaf.micrometros.registry.ring.SampleTimes;

/**
 * A distribution summary that writes each amount to the ring of the recording thread and keeps nothing: its
 * count, total, maximum and snapshot read as zero, and are the consumer's to compute.
 */
public final class MicrometrosDistributionSummary extends AbstractMeter implements DistributionSummary, IndexedMeter {

    private final int meterIndex;
    private final RingAssignments rings;
    private final SampleTimes sampleTimes;

    MicrometrosDistributionSummary(Meter.Id id, int meterIndex, RingAssignments rings, SampleTimes sampleTimes) {
        super(id);
        this.meterIndex = meterIndex;
        this.rings = rings;
        this.sampleTimes = sampleTimes;
    }

    @Override
    public int meterIndex() {
        return meterIndex;
    }

    /**
     * The amount is written as given: the consumer applies the scale.
     */
    @Override
    public void record(double amount) {
        if (amount >= 0) {
            rings.ofCurrentThread().write(meterIndex, sampleTimes.now(), Double.doubleToRawLongBits(amount));
        }
    }

    @Override
    public long count() {
        return 0;
    }

    @Override
    public double totalAmount() {
        return 0;
    }

    @Override
    public double max() {
        return 0;
    }

    @Override
    public HistogramSnapshot takeSnapshot() {
        return HistogramSnapshot.empty(0, 0, 0);
    }
}
