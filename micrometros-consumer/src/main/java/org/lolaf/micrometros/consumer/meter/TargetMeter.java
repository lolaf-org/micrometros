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

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.distribution.HistogramSupport;

/**
 * A meter of a target registry, with what feeding it from samples takes.
 */
public interface TargetMeter {

    /**
     * @return what to remove from the registry with it: several when Micrometer has no one meter that fits
     */
    List<Meter> meters();

    /**
     * @param value a sample's value, as the producer wrote it
     */
    void record(long value);

    /**
     * Takes in what the producer recorded outside the rings: a counter's increments.
     */
    default void catchUp() {
    }

    /**
     * @return what takes the snapshots of a timer or a distribution summary, nothing for the others
     */
    default Optional<HistogramSupport> distribution() {
        return Optional.empty();
    }
}
