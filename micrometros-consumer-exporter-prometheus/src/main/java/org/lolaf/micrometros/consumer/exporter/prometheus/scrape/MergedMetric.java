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

import io.prometheus.metrics.model.snapshots.ClassicHistogramBuckets;
import io.prometheus.metrics.model.snapshots.CounterSnapshot;
import io.prometheus.metrics.model.snapshots.CounterSnapshot.CounterDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.DataPointSnapshot;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot.GaugeDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.HistogramSnapshot;
import io.prometheus.metrics.model.snapshots.HistogramSnapshot.HistogramDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.InfoSnapshot;
import io.prometheus.metrics.model.snapshots.InfoSnapshot.InfoDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.Labels;
import io.prometheus.metrics.model.snapshots.MetricMetadata;
import io.prometheus.metrics.model.snapshots.MetricSnapshot;
import io.prometheus.metrics.model.snapshots.SummarySnapshot;
import io.prometheus.metrics.model.snapshots.SummarySnapshot.SummaryDataPointSnapshot;

/**
 * One metric of every producer. A timer with buckets in one application and without in another is a histogram for
 * both, the second with the one bucket that holds everything.
 */
final class MergedMetric {

    private final Map<Labels, DataPointSnapshot> series;
    private MetricSnapshot model;

    MergedMetric(MetricSnapshot first) {
        this.series = new LinkedHashMap<>();
        this.model = first;
    }

    /**
     * @return whether it was added, which takes a type that fits
     */
    boolean add(MetricSnapshot snapshot) {
        if (model instanceof SummarySnapshot && isHistogram(snapshot)) {
            model = snapshot;
        } else if (!isOfTheModelType(snapshot) && !(isHistogram(model) && snapshot instanceof SummarySnapshot)) {
            return false;
        }
        for (DataPointSnapshot point : snapshot.getDataPoints()) {
            series.put(point.getLabels(), point);
        }
        return true;
    }

    boolean losesPercentiles() {
        return isHistogram(model) && series.values().stream()
                .anyMatch(point -> point instanceof SummaryDataPointSnapshot summary
                        && summary.getQuantiles().size() > 0);
    }

    MetricSnapshot merged() {
        MetricMetadata metadata = model.getMetadata();
        if (model instanceof CounterSnapshot) {
            return new CounterSnapshot(metadata, points(CounterDataPointSnapshot.class));
        }
        if (model instanceof GaugeSnapshot) {
            return new GaugeSnapshot(metadata, points(GaugeDataPointSnapshot.class));
        }
        if (model instanceof InfoSnapshot) {
            return new InfoSnapshot(metadata, points(InfoDataPointSnapshot.class));
        }
        if (model instanceof SummarySnapshot) {
            return new SummarySnapshot(metadata, points(SummaryDataPointSnapshot.class));
        }
        if (model instanceof HistogramSnapshot histogram) {
            return new HistogramSnapshot(histogram.isGaugeHistogram(), metadata,
                    series.values().stream().map(MergedMetric::histogramPoint).toList());
        }
        throw new IllegalStateException("No Micrometer meter is a " + model.getClass().getSimpleName());
    }

    private <T extends DataPointSnapshot> List<T> points(Class<T> type) {
        return series.values().stream().map(type::cast).toList();
    }

    private static HistogramDataPointSnapshot histogramPoint(DataPointSnapshot point) {
        if (point instanceof SummaryDataPointSnapshot summary) {
            ClassicHistogramBuckets everything = ClassicHistogramBuckets.of(
                    new double[] {Double.POSITIVE_INFINITY}, new long[] {summary.getCount()});
            return new HistogramDataPointSnapshot(everything, summary.getSum(), summary.getLabels(),
                    summary.getExemplars(), summary.getCreatedTimestampMillis());
        }
        return (HistogramDataPointSnapshot) point;
    }

    private boolean isOfTheModelType(MetricSnapshot snapshot) {
        return snapshot.getClass() == model.getClass() && isHistogram(snapshot) == isHistogram(model);
    }

    /**
     * Rather than the gauge histogram of a long task timer, which counts what is under way.
     */
    private static boolean isHistogram(MetricSnapshot snapshot) {
        return snapshot instanceof HistogramSnapshot histogram && !histogram.isGaugeHistogram();
    }
}
