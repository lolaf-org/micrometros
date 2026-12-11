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
package org.lolaf.micrometros.benchmarks.application;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * An application with no consumer.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class InProcessMetrics implements ApplicationMetrics {

    @Getter
    private final MeterRegistry registry;

    private final Runnable scraping;

    /**
     * Meters that record nothing: what the application costs by itself.
     */
    static InProcessMetrics none() {
        return new InProcessMetrics(new CompositeMeterRegistry(), () -> { });
    }

    static InProcessMetrics prometheus() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        return new InProcessMetrics(registry, registry::scrape);
    }

    @Override
    public void scrape() {
        scraping.run();
    }

    @Override
    public void close() {
        registry.close();
    }
}
