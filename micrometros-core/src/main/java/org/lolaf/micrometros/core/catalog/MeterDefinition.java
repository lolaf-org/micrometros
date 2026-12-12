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
package org.lolaf.micrometros.core.catalog;

import java.util.Map;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

/**
 * Everything the application decided for a meter, as plain values, once its own filters have run.
 */
@Value
@Builder
public class MeterDefinition {

    @NonNull
    MeterType type;
    @NonNull
    String name;
    String description;
    String baseUnit;
    @Singular
    Map<String, String> tags;
    /**
     * For a timer and a distribution summary only.
     */
    DistributionDefinition distribution;
    /**
     * What a distribution summary multiplies each amount by. The consumer applies it, not the hot path.
     */
    @Builder.Default
    double scale = 1;
    /**
     * For a counter only: where its cells are.
     */
    int counterRowIndex;

    /**
     * For a polled meter only: where its cells are.
     */
    int polledRowIndex;

    /**
     * For a timer and a distribution summary only: where the consumer writes their snapshots, null if it does not.
     */
    Integer snapshotRowIndex;
}
