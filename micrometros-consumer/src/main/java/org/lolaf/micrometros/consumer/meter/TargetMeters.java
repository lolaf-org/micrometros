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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.catalog.DistributionDefinition;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.counter.CounterRowsReader;

/**
 * Builds in a target registry the meter a catalog event defines. What the application left unset is left unset,
 * so that the target registry applies its own defaults.
 */
@UtilityClass
public class TargetMeters {

    public static TargetMeter register(
            MeterDefinition definition, MeterRegistry registry, CounterRowsReader counterRows) {
        switch (definition.type()) {
            case TIMER:
                return new TargetTimer(timer(definition).register(registry));
            case DISTRIBUTION_SUMMARY:
                return new TargetDistributionSummary(distributionSummary(definition).register(registry));
            case COUNTER:
                return new TargetCounter(
                        counter(definition).register(registry), counterRows.row(definition.counterRowIndex()));
            default:
                throw new IllegalArgumentException("No target meter for a " + definition.type());
        }
    }

    /**
     * The producer's bounds of a timer are nanoseconds, as Micrometer keeps them.
     */
    private static Timer.Builder timer(MeterDefinition definition) {
        DistributionDefinition distribution = definition.distribution();
        return Timer.builder(definition.name())
                .description(definition.description())
                .tags(tags(definition.tags()))
                .publishPercentiles(distribution.percentiles())
                .percentilePrecision(distribution.percentilePrecision())
                .publishPercentileHistogram(distribution.percentileHistogram())
                .serviceLevelObjectives(durations(distribution.serviceLevelObjectives()))
                .minimumExpectedValue(duration(distribution.minimumExpectedValue()))
                .maximumExpectedValue(duration(distribution.maximumExpectedValue()))
                .distributionStatisticExpiry(distribution.expiry())
                .distributionStatisticBufferLength(distribution.bufferLength());
    }

    private static DistributionSummary.Builder distributionSummary(MeterDefinition definition) {
        DistributionDefinition distribution = definition.distribution();
        return DistributionSummary.builder(definition.name())
                .description(definition.description())
                .baseUnit(definition.baseUnit())
                .tags(tags(definition.tags()))
                .scale(definition.scale())
                .publishPercentiles(distribution.percentiles())
                .percentilePrecision(distribution.percentilePrecision())
                .publishPercentileHistogram(distribution.percentileHistogram())
                .serviceLevelObjectives(distribution.serviceLevelObjectives())
                .minimumExpectedValue(distribution.minimumExpectedValue())
                .maximumExpectedValue(distribution.maximumExpectedValue())
                .distributionStatisticExpiry(distribution.expiry())
                .distributionStatisticBufferLength(distribution.bufferLength());
    }

    private static Counter.Builder counter(MeterDefinition definition) {
        return Counter.builder(definition.name())
                .description(definition.description())
                .baseUnit(definition.baseUnit())
                .tags(tags(definition.tags()));
    }

    private static List<Tag> tags(Map<String, String> tags) {
        List<Tag> converted = new ArrayList<>(tags.size());
        tags.forEach((key, value) -> converted.add(Tag.of(key, value)));
        return converted;
    }

    private static Duration[] durations(double[] nanos) {
        return nanos == null ? null : Arrays.stream(nanos).mapToObj(TargetMeters::duration).toArray(Duration[]::new);
    }

    private static Duration duration(Double nanos) {
        return nanos == null ? null : Duration.ofNanos(nanos.longValue());
    }
}
