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
package org.lolaf.micrometros.benchmarks.meter;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Timer;

/**
 * The statistics a timer or a summary keeps of its samples. Buckets and percentiles are never asked for together:
 * Prometheus would then export the buckets only, and OTLP keep nothing else.
 */
public enum Distribution {

    /**
     * The count, the total and the maximum only.
     */
    NONE,

    /**
     * Buckets, from which the monitoring system computes percentiles.
     */
    HISTOGRAM {
        @Override
        public Timer.Builder applyTo(Timer.Builder timer) {
            return timer.publishPercentileHistogram();
        }

        @Override
        public DistributionSummary.Builder applyTo(DistributionSummary.Builder summary) {
            return summary.publishPercentileHistogram();
        }
    },

    /**
     * Percentiles computed by the registry itself: the costliest to record.
     */
    PERCENTILES {
        @Override
        public Timer.Builder applyTo(Timer.Builder timer) {
            return timer.publishPercentiles(PUBLISHED);
        }

        @Override
        public DistributionSummary.Builder applyTo(DistributionSummary.Builder summary) {
            return summary.publishPercentiles(PUBLISHED);
        }
    };

    private static final double[] PUBLISHED = {0.5, 0.95, 0.99, 0.999};

    public Timer.Builder applyTo(Timer.Builder timer) {
        return timer;
    }

    public DistributionSummary.Builder applyTo(DistributionSummary.Builder summary) {
        return summary;
    }
}
