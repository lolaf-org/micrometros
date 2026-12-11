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
package org.lolaf.micrometros.benchmarks.record;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.micrometer.registry.otlp.OtlpConfig;
import io.micrometer.registry.otlp.OtlpMeterRegistry;

/**
 * The Micrometer registries micrometros is compared with.
 */
public enum MicrometerRegistry {

    /**
     * The least a Micrometer registry does.
     */
    SIMPLE {
        @Override
        MeterRegistry create() {
            return new SimpleMeterRegistry();
        }
    },

    /**
     * What users run most; nothing scrapes it here.
     */
    PROMETHEUS {
        @Override
        MeterRegistry create() {
            return new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        }
    },

    /**
     * One the consumer's Boot application exports to, recording as in production; it never publishes here.
     */
    OTLP {
        @Override
        MeterRegistry create() {
            OtlpConfig neverPublishes = key -> "otlp.enabled".equals(key) ? "false" : null;
            return new OtlpMeterRegistry(neverPublishes, Clock.SYSTEM);
        }
    };

    abstract MeterRegistry create();
}
