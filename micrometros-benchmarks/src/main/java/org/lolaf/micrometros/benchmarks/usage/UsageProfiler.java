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
package org.lolaf.micrometros.benchmarks.usage;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.openjdk.jmh.infra.BenchmarkParams;
import org.openjdk.jmh.infra.IterationParams;
import org.openjdk.jmh.profile.InternalProfiler;
import org.openjdk.jmh.results.AggregationPolicy;
import org.openjdk.jmh.results.IterationResult;
import org.openjdk.jmh.results.ScalarResult;

/**
 * Has JMH report the measurements of a benchmark that are not a time per operation, averaged over its forks: JMH's
 * own auxiliary counters would be added up. Without {@code -prof} and the name of this class, they are not reported.
 */
public final class UsageProfiler implements InternalProfiler {

    private static final List<ScalarResult> MEASUREMENTS = new CopyOnWriteArrayList<>();

    /**
     * Adds a measurement to the iteration that is running.
     */
    public static void report(String name, double value, String unit) {
        MEASUREMENTS.add(new ScalarResult(name, value, unit, AggregationPolicy.AVG));
    }

    @Override
    public void beforeIteration(BenchmarkParams benchmark, IterationParams iteration) {
        MEASUREMENTS.clear();
    }

    @Override
    public Collection<ScalarResult> afterIteration(
            BenchmarkParams benchmark, IterationParams iteration, IterationResult result) {
        return List.copyOf(MEASUREMENTS);
    }

    @Override
    public String getDescription() {
        return "What the benchmark measured of the application and of the consumer";
    }
}
