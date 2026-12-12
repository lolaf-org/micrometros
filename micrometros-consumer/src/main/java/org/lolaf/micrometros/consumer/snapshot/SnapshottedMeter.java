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
package org.lolaf.micrometros.consumer.snapshot;

import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.HistogramSupport;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.snapshot.MeterSnapshot;
import org.lolaf.micrometros.core.snapshot.SnapshotRow;

/**
 * A timer or a distribution summary of a target registry, with the row its snapshots go to.
 */
@RequiredArgsConstructor
final class SnapshottedMeter {

    private final HistogramSupport meter;
    /**
     * Those the producer asked for, in its order: the target registry may compute others.
     */
    private final double[] percentiles;
    private final SnapshotRow row;

    void writeSnapshot() {
        HistogramSnapshot snapshot = meter.takeSnapshot();
        double[] values = new double[percentiles.length];
        for (int index = 0; index < values.length; index++) {
            values[index] = valueAt(percentiles[index], snapshot.percentileValues());
        }
        row.write(new MeterSnapshot(snapshot.count(), snapshot.total(), snapshot.max(), values));
    }

    private static double valueAt(double percentile, ValueAtPercentile[] computed) {
        for (ValueAtPercentile value : computed) {
            if (value.percentile() == percentile) {
                return value.value();
            }
        }
        return Double.NaN;
    }
}
