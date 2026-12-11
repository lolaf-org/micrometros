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

import java.time.Duration;

import lombok.Builder;
import lombok.Value;

/**
 * What the application asked of a timer's or a distribution summary's statistics. The producer computes none of
 * them: it sends them so that the consumer builds the same meter. Anything the application left unset is null
 * here too, and the consumer's registry then applies its own default.
 */
@Value
@Builder
public class DistributionDefinition {

    double[] percentiles;
    Integer percentilePrecision;
    Boolean percentileHistogram;
    double[] serviceLevelObjectives;
    Double minimumExpectedValue;
    Double maximumExpectedValue;
    Duration expiry;
    Integer bufferLength;
}