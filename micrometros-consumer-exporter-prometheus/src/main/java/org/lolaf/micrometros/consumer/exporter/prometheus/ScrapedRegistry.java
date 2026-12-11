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
package org.lolaf.micrometros.consumer.exporter.prometheus;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import io.micrometer.core.instrument.Clock;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import io.prometheus.metrics.model.snapshots.MetricSnapshots;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * The meters of one producer, scraped until the registry is closed.
 */
@Slf4j
final class ScrapedRegistry extends PrometheusMeterRegistry {

    private final ProducerIdentity identity;
    private final Consumer<ScrapedRegistry> onClose;
    private final AtomicBoolean failureLogged;

    ScrapedRegistry(
            ProducerIdentity identity, PrometheusConfig config, Clock clock, Consumer<ScrapedRegistry> onClose) {
        super(config, new PrometheusRegistry(), clock);
        this.identity = identity;
        this.onClose = onClose;
        this.failureLogged = new AtomicBoolean();
    }

    /**
     * @return nothing when they cannot be read, as with two meters whose labels become the same: one application must
     *         not hide the others
     */
    MetricSnapshots scrapeSafely() {
        try {
            return getPrometheusRegistry().scrape();
        } catch (RuntimeException e) {
            if (failureLogged.compareAndSet(false, true)) {
                log.error("Micrometros cannot export {} of instance {} to Prometheus",
                        identity.applicationName(), identity.instanceName(), e);
            }
            return MetricSnapshots.of();
        }
    }

    boolean isNamedLike(ProducerIdentity other) {
        return identity.applicationName().equals(other.applicationName())
                && identity.instanceName().equals(other.instanceName());
    }

    @Override
    public void close() {
        onClose.accept(this);
        super.close();
    }
}
