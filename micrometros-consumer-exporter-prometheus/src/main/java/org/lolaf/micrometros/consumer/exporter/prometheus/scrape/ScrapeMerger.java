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
package org.lolaf.micrometros.consumer.exporter.prometheus.scrape;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import io.prometheus.metrics.model.snapshots.MetricSnapshot;
import io.prometheus.metrics.model.snapshots.MetricSnapshots;

import lombok.extern.slf4j.Slf4j;

/**
 * Makes one page of what several producers export. Prometheus wants each metric once, of one type, and each series
 * once, which producers that know nothing of one another do not ensure.
 */
@Slf4j
public final class ScrapeMerger {

    private final Set<String> loggedMetrics;

    public ScrapeMerger() {
        this.loggedMetrics = ConcurrentHashMap.newKeySet();
    }

    /**
     * @param producers the oldest first: it decides of a metric's type, and the newest of a series' value
     */
    public MetricSnapshots merge(List<MetricSnapshots> producers) {
        Map<String, MergedMetric> metrics = new LinkedHashMap<>();
        for (MetricSnapshots producer : producers) {
            for (MetricSnapshot snapshot : producer) {
                String name = snapshot.getMetadata().getPrometheusName();
                MergedMetric metric = metrics.computeIfAbsent(name, newName -> new MergedMetric(snapshot));
                if (!metric.add(snapshot)) {
                    logOnce(name, "Micrometros does not export the metric {} of every application to Prometheus:"
                            + " its type is not the same in all of them");
                }
            }
        }
        MetricSnapshots.Builder page = MetricSnapshots.builder();
        metrics.forEach((name, metric) -> {
            if (metric.losesPercentiles()) {
                logOnce(name, "Micrometros does not export the percentiles of {} to Prometheus:"
                        + " another application has a histogram of that name");
            }
            page.metricSnapshot(metric.merged());
        });
        return page.build();
    }

    private void logOnce(String name, String message) {
        if (loggedMetrics.add(name)) {
            log.warn(message, name);
        }
    }
}
