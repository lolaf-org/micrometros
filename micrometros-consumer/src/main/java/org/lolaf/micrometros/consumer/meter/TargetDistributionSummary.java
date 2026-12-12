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
import java.util.Optional;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.distribution.HistogramSupport;

import lombok.RequiredArgsConstructor;

/**
 * Registered with the producer's scale, which Micrometer applies to the amount as written.
 */
@RequiredArgsConstructor
final class TargetDistributionSummary implements TargetMeter {

    private final DistributionSummary summary;

    @Override
    public List<Meter> meters() {
        return List.of(summary);
    }

    @Override
    public void record(long amountBits) {
        summary.record(Double.longBitsToDouble(amountBits));
    }

    @Override
    public Optional<HistogramSupport> distribution() {
        return Optional.of(summary);
    }
}
