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

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.prometheusmetrics.PrometheusNamingConvention;
import io.prometheus.metrics.model.snapshots.MetricSnapshots;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.consumer.exporter.prometheus.scrape.ScrapeMerger;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * Shows the meters of all the producers on one page, with labels that tell the producers apart.
 */
@Slf4j
final class PrometheusExporter implements RegistryFactory {

    private static final PrometheusNamingConvention NAMING = new PrometheusNamingConvention();

    private final PrometheusExporterProperties properties;
    private final List<ScrapedRegistry> registries;
    private final ScrapeMerger merger;

    PrometheusExporter(PrometheusExporterProperties properties) {
        this.properties = properties;
        this.registries = new CopyOnWriteArrayList<>();
        this.merger = new ScrapeMerger();
    }

    @Override
    public MeterRegistry create(ProducerIdentity identity, Clock sampleClock) {
        warnIfNamesAreTaken(identity);
        ScrapedRegistry registry = new ScrapedRegistry(
                identity, new ExporterPrometheusConfig(properties), sampleClock, registries::remove);
        registry.config().commonTags(labels(identity));
        if (!identity.attributes().isEmpty()) {
            Gauge.builder("target.info", () -> 1)
                    .description("The attributes of the application")
                    .tags(labels(identity.attributes()))
                    .register(registry);
        }
        registries.add(registry);
        return registry;
    }

    MetricSnapshots scrape() {
        return merger.merge(registries.stream().map(ScrapedRegistry::scrapeSafely).toList());
    }

    private Tags labels(ProducerIdentity identity) {
        Tags labels = Tags.of(
                properties.applicationLabel(), identity.applicationName(),
                properties.instanceLabel(), identity.instanceName());
        for (String attribute : properties.attributeLabels()) {
            String value = identity.attributes().get(attribute);
            if (value != null) {
                labels = labels.and(NAMING.tagKey(attribute), value);
            }
        }
        return labels.and(labels(properties.labels()));
    }

    /**
     * Under their Prometheus names, as two labels that only differ before would have the registry refuse every meter.
     */
    private static Tags labels(Map<String, String> values) {
        Tags labels = Tags.empty();
        for (Map.Entry<String, String> value : values.entrySet()) {
            labels = labels.and(NAMING.tagKey(value.getKey()), value.getValue());
        }
        return labels;
    }

    private void warnIfNamesAreTaken(ProducerIdentity identity) {
        if (registries.stream().anyMatch(registry -> registry.isNamedLike(identity))) {
            log.warn("Micrometros already exports an application {} of instance {} to Prometheus: if both are running,"
                    + " give each an instance name of its own, or only one is shown",
                    identity.applicationName(), identity.instanceName());
        }
    }
}
