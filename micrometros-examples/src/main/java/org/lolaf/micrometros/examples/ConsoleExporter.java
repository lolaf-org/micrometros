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
package org.lolaf.micrometros.examples;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * Exports the metrics of every application to the console, as Prometheus would read them. An exporter to any other
 * backend creates its Micrometer registries the same way, with the sample clock.
 */
final class ConsoleExporter implements RegistryFactory {

    private final List<PrometheusMeterRegistry> registries;

    ConsoleExporter() {
        this.registries = new CopyOnWriteArrayList<>();
    }

    @Override
    public MeterRegistry create(ProducerIdentity identity, Clock sampleClock) {
        PrometheusMeterRegistry registry =
                new PrometheusMeterRegistry(PrometheusConfig.DEFAULT, new PrometheusRegistry(), sampleClock);
        registry.config().commonTags("application", identity.applicationName());
        registries.add(registry);
        return registry;
    }

    /**
     * Prints the metrics of each running application.
     */
    void print() {
        registries.removeIf(MeterRegistry::isClosed);
        registries.forEach(registry -> System.out.println(registry.scrape()));
    }
}
