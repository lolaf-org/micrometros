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

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.catalog.DistributionDefinition;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.catalog.MeterType;

/**
 * Turns what Micrometer knows of a meter into the plain values the catalog carries.
 */
@UtilityClass
public class MeterDefinitions {

    /**
     * The unit is left out: a timer's is the base time unit of the consumer's registry, not of this one.
     *
     * @param snapshotRowIndex null if the consumer writes no snapshots
     */
    public static MeterDefinition timer(
            Meter.Id id, DistributionStatisticConfig distribution, Integer snapshotRowIndex) {
        return definition(MeterType.TIMER, id)
                .distribution(distribution(distribution))
                .snapshotRowIndex(snapshotRowIndex)
                .build();
    }

    /**
     * @param snapshotRowIndex null if the consumer writes no snapshots
     */
    public static MeterDefinition distributionSummary(
            Meter.Id id, DistributionStatisticConfig distribution, double scale, Integer snapshotRowIndex) {
        return definition(MeterType.DISTRIBUTION_SUMMARY, id)
                .baseUnit(id.getBaseUnit())
                .distribution(distribution(distribution))
                .scale(scale)
                .snapshotRowIndex(snapshotRowIndex)
                .build();
    }

    public static MeterDefinition counter(Meter.Id id, int counterRowIndex) {
        return definition(MeterType.COUNTER, id)
                .baseUnit(id.getBaseUnit())
                .counterRowIndex(counterRowIndex)
                .build();
    }

    public static MeterDefinition gauge(Meter.Id id, int polledRowIndex) {
        return polled(MeterType.GAUGE, id, polledRowIndex).baseUnit(id.getBaseUnit()).build();
    }

    /**
     * Without its unit, like a timer.
     */
    public static MeterDefinition timeGauge(Meter.Id id, int polledRowIndex) {
        return polled(MeterType.TIME_GAUGE, id, polledRowIndex).build();
    }

    /**
     * Without its unit, like a timer.
     */
    public static MeterDefinition longTaskTimer(Meter.Id id, int polledRowIndex) {
        return polled(MeterType.LONG_TASK_TIMER, id, polledRowIndex).build();
    }

    public static MeterDefinition functionCounter(Meter.Id id, int polledRowIndex) {
        return polled(MeterType.FUNCTION_COUNTER, id, polledRowIndex).baseUnit(id.getBaseUnit()).build();
    }

    /**
     * Without its unit, like a timer.
     */
    public static MeterDefinition functionTimer(Meter.Id id, int polledRowIndex) {
        return polled(MeterType.FUNCTION_TIMER, id, polledRowIndex).build();
    }

    private static MeterDefinition.MeterDefinitionBuilder polled(MeterType type, Meter.Id id, int polledRowIndex) {
        return definition(type, id).polledRowIndex(polledRowIndex);
    }

    private static MeterDefinition.MeterDefinitionBuilder definition(MeterType type, Meter.Id id) {
        MeterDefinition.MeterDefinitionBuilder definition =
                MeterDefinition.builder().type(type).name(id.getName()).description(id.getDescription());
        for (Tag tag : id.getTagsAsIterable()) {
            definition.tag(tag.getKey(), tag.getValue());
        }
        return definition;
    }

    private static DistributionDefinition distribution(DistributionStatisticConfig distribution) {
        return DistributionDefinition.builder()
                .percentiles(distribution.getPercentiles())
                .percentilePrecision(distribution.getPercentilePrecision())
                .percentileHistogram(distribution.isPercentileHistogram())
                .serviceLevelObjectives(distribution.getServiceLevelObjectiveBoundaries())
                .minimumExpectedValue(distribution.getMinimumExpectedValueAsDouble())
                .maximumExpectedValue(distribution.getMaximumExpectedValueAsDouble())
                .expiry(distribution.getExpiry())
                .bufferLength(distribution.getBufferLength())
                .build();
    }
}
