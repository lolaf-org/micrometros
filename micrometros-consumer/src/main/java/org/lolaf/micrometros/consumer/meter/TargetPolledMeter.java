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

import io.micrometer.core.instrument.Meter;

import lombok.RequiredArgsConstructor;

/**
 * A meter that reads its cells when it is exported, and has no samples.
 */
@RequiredArgsConstructor
final class TargetPolledMeter implements TargetMeter {

    private final List<Meter> meters;

    @Override
    public List<Meter> meters() {
        return meters;
    }

    @Override
    public void record(long value) {
        // The producer writes its values in its cells, never in a ring.
    }
}
