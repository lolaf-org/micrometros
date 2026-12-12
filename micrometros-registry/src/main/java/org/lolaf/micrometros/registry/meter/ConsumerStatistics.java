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

import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.snapshot.MeterSnapshot;
import org.lolaf.micrometros.core.snapshot.SnapshotRow;

/**
 * Read from the last snapshot the consumer wrote. Without its histogram: only the consumer's registry knows its
 * buckets, so their place cannot be reserved here.
 */
@RequiredArgsConstructor
final class ConsumerStatistics implements MeterStatistics {

    private final SnapshotRow row;
    private final double[] percentiles;

    @Override
    public long count() {
        return row.count();
    }

    @Override
    public double total() {
        return row.total();
    }

    @Override
    public double max() {
        return row.max();
    }

    @Override
    public HistogramSnapshot takeSnapshot() {
        MeterSnapshot snapshot = row.read();
        ValueAtPercentile[] values = new ValueAtPercentile[percentiles.length];
        for (int index = 0; index < values.length; index++) {
            values[index] = new ValueAtPercentile(percentiles[index], snapshot.percentileValues()[index]);
        }
        return new HistogramSnapshot(snapshot.count(), snapshot.total(), snapshot.max(), values, null, null);
    }
}
