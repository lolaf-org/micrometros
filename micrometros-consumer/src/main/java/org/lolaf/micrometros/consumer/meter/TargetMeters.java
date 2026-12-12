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
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.NamingConvention;
import io.micrometer.core.instrument.util.TimeUtils;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.catalog.DistributionDefinition;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.counter.CounterRowsReader;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.polled.PolledRowsReader;

/**
 * Builds in a session's target registry the meter a catalog event defines. What the application left unset is left
 * unset, so that the target registry applies its own defaults. For any thread.
 */
@RequiredArgsConstructor
public final class TargetMeters {

    private static final String MAX_SUFFIX = ".max";

    private final MeterRegistry registry;
    private final CounterRowsReader counterRows;
    private final PolledRowsReader polledRows;

    public TargetMeter register(MeterDefinition definition) {
        if (definition.type().polled()) {
            return new TargetPolledMeter(
                    registerPolled(definition, polledRows.row(definition.polledRowIndex())));
        }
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

    public void remove(Meter meter) {
        registry.remove(meter);
    }

    /**
     * Closes the registry, which publishes what it holds.
     */
    public void close() {
        registry.close();
    }

    private List<Meter> registerPolled(MeterDefinition definition, PolledRow row) {
        switch (definition.type()) {
            case GAUGE:
                return List.of(gauge(definition, row).register(registry));
            case TIME_GAUGE:
                return List.of(timeGauge(definition, row).register(registry));
            case FUNCTION_COUNTER:
                return List.of(functionCounter(definition, row).register(registry));
            case FUNCTION_TIMER:
                return List.of(functionTimer(definition, row).register(registry));
            case LONG_TASK_TIMER:
                return longTaskTimer(definition, row);
            default:
                throw new IllegalArgumentException("No target meter for a " + definition.type());
        }
    }

    /**
     * Micrometer's long task timer only measures tasks of its own, so two meters make one: backends that export totals
     * get the active tasks and their duration as they would a count and a total.
     */
    private List<Meter> longTaskTimer(MeterDefinition definition, PolledRow row) {
        FunctionTimer activeTasks = functionTimer(definition, row).register(registry);
        return List.of(activeTasks, longestTask(definition, row, activeTasks));
    }

    /**
     * Named as the maximum of a timer: where the naming convention ends a name with its unit, "max" comes after it.
     */
    private Gauge longestTask(MeterDefinition definition, PolledRow row, FunctionTimer activeTasks) {
        NamingConvention convention = registry.config().namingConvention();
        String unit = activeTasks.getId().getBaseUnit();
        String name = definition.name() + MAX_SUFFIX;
        if (convention.name(name, Meter.Type.GAUGE, unit).equals(convention.name(name, Meter.Type.GAUGE, null))) {
            return TimeGauge.builder(name, row, TimeUnit.NANOSECONDS, cell(row, PolledRow.MAX_NANOS))
                    .description(definition.description())
                    .tags(tags(definition.tags()))
                    .register(registry);
        }
        String nameWithUnit = convention.name(definition.name(), Meter.Type.LONG_TASK_TIMER, unit) + MAX_SUFFIX;
        TimeUnit timeUnit = activeTasks.baseTimeUnit();
        return Gauge.builder(nameWithUnit, row,
                        held -> TimeUtils.nanosToUnit(row.get(PolledRow.MAX_NANOS), timeUnit))
                .description(definition.description())
                .tags(tags(definition.tags()))
                .register(registry);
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

    private static Gauge.Builder<PolledRow> gauge(MeterDefinition definition, PolledRow row) {
        return Gauge.builder(definition.name(), row, cell(row, PolledRow.VALUE))
                .description(definition.description())
                .baseUnit(definition.baseUnit())
                .tags(tags(definition.tags()));
    }

    private static TimeGauge.Builder<PolledRow> timeGauge(MeterDefinition definition, PolledRow row) {
        return TimeGauge.builder(definition.name(), row, TimeUnit.NANOSECONDS, cell(row, PolledRow.VALUE))
                .description(definition.description())
                .tags(tags(definition.tags()));
    }

    private static FunctionCounter.Builder<PolledRow> functionCounter(MeterDefinition definition, PolledRow row) {
        return FunctionCounter.builder(definition.name(), row, cell(row, PolledRow.VALUE))
                .description(definition.description())
                .baseUnit(definition.baseUnit())
                .tags(tags(definition.tags()));
    }

    private static FunctionTimer.Builder<PolledRow> functionTimer(MeterDefinition definition, PolledRow row) {
        return FunctionTimer.builder(
                        definition.name(),
                        row,
                        held -> (long) row.get(PolledRow.COUNT),
                        cell(row, PolledRow.TOTAL_NANOS),
                        TimeUnit.NANOSECONDS)
                .description(definition.description())
                .tags(tags(definition.tags()));
    }

    /**
     * Micrometer holds the row weakly and the function strongly, so the function holds the row: the meter would stop
     * being exported at the next garbage collection.
     */
    private static ToDoubleFunction<PolledRow> cell(PolledRow row, int cell) {
        return held -> row.get(cell);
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
