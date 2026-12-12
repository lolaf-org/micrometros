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
package org.lolaf.micrometros.registry;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.tck.MeterRegistryCompatibilityKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDir;

/**
 * Micrometer's own tests of a registry, without those that read back what a timer or a distribution summary recorded:
 * the consumer computes the statistics, and here there is none.
 */
@ExtendWith(MicrometerCompatibilityTest.SkipStatisticsReadBack.class)
class MicrometerCompatibilityTest extends MeterRegistryCompatibilityKit {

    @TempDir
    Path rootDirectory;

    @AfterEach
    void closeRegistry() {
        registry.close();
    }

    @Override
    public MeterRegistry registry() {
        return new MicrometrosMeterRegistry(
                MicrometrosSettings.builder().applicationName("orders").rootDirectory(rootDirectory).build(),
                new MockClock());
    }

    @Override
    public Duration step() {
        return Duration.ofMinutes(1);
    }

    /**
     * By name, so that a test a later version of Micrometer adds is run.
     */
    static final class SkipStatisticsReadBack implements ExecutionCondition {

        private static final Map<String, Set<String>> SKIPPED = Map.of(
                "MeterRegistryCompatibilityKit", Set.of("findMetersByValue"),
                "DistributionSummaryTck", Set.of(
                        "record",
                        "recordZero",
                        "scale",
                        "percentiles",
                        "histogramCounts",
                        "histogramCountsPublishPercentileHistogramAndSlos"),
                "TimerTck", Set.of(
                        "closeable",
                        "record",
                        "recordCallableException",
                        "recordDuration",
                        "recordMax",
                        "recordWithObservation",
                        "recordWithObservationAndScope",
                        "recordWithRunnable",
                        "recordWithSample",
                        "recordWithSupplier",
                        "recordZero",
                        "wrapSupplier",
                        "percentiles",
                        "histogramCounts",
                        "histogramCountsPublishPercentileHistogramAndSlos"));

        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            return context.getTestMethod().filter(SkipStatisticsReadBack::readsStatisticsBack).isPresent()
                    ? ConditionEvaluationResult.disabled("The consumer computes the statistics")
                    : ConditionEvaluationResult.enabled("");
        }

        private static boolean readsStatisticsBack(Method test) {
            return SKIPPED.getOrDefault(test.getDeclaringClass().getSimpleName(), Set.of()).contains(test.getName());
        }
    }
}
