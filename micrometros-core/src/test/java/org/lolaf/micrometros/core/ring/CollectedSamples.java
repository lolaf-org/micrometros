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

import java.util.ArrayList;
import java.util.List;

final class CollectedSamples implements SampleHandler {

    private final List<Integer> meterIndexes;

    private final List<Integer> sampleTimes;

    private final List<Long> values;

    CollectedSamples() {
        this.meterIndexes = new ArrayList<>();
        this.sampleTimes = new ArrayList<>();
        this.values = new ArrayList<>();
    }

    @Override
    public void handle(int meterIndex, int sampleTime, long value) {
        meterIndexes.add(meterIndex);
        sampleTimes.add(sampleTime);
        values.add(value);
    }

    List<Integer> meterIndexes() {
        return meterIndexes;
    }

    List<Integer> sampleTimes() {
        return sampleTimes;
    }

    List<Long> values() {
        return values;
    }
}
