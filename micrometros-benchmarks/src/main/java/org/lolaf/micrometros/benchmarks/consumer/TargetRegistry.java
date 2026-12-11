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
package org.lolaf.micrometros.benchmarks.consumer;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;

/**
 * The registry the consumer records into. Prometheus rather than Micrometer's simple registry, which keeps no
 * buckets.
 */
public enum TargetRegistry {

    /**
     * Its meters do nothing, which leaves what the consumer itself costs.
     */
    NOOP {
        @Override
        PrometheusMeterRegistry create(Clock clock) {
            PrometheusMeterRegistry registry = PROMETHEUS.create(clock);
            registry.config().meterFilter(MeterFilter.deny());
            return registry;
        }
    },

    PROMETHEUS {
        @Override
        PrometheusMeterRegistry create(Clock clock) {
            return new PrometheusMeterRegistry(PrometheusConfig.DEFAULT, new PrometheusRegistry(), clock);
        }
    };

    abstract PrometheusMeterRegistry create(Clock clock);
}
