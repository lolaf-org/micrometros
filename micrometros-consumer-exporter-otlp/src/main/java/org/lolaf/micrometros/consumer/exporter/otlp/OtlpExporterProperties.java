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
package org.lolaf.micrometros.consumer.exporter.otlp;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.micrometer.registry.otlp.CompressionMode;
import io.micrometer.registry.otlp.HistogramFlavor;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The exporter's settings. One left out has Micrometer's default, which the standard OTEL_EXPORTER_OTLP environment
 * variables change.
 *
 * @param url                          where the metrics are sent. By default http://localhost:4318/v1/metrics.
 * @param step                         how often they are sent. By default every minute.
 * @param connectTimeout               the longest wait for the collector to accept a connection
 * @param readTimeout                  the longest wait for the collector to answer
 * @param headers                      headers of each request, such as an API key
 * @param resourceAttributes           attributes of every application, which replace those it gives itself
 * @param compressionMode              none or gzip. By default none.
 * @param batchSize                    the most meters in a request. By default 10000.
 * @param baseTimeUnit                 the unit of the timers. By default milliseconds.
 * @param histogramFlavor              explicit_bucket_histogram or base2_exponential_bucket_histogram. By default
 *                                     the first.
 * @param histogramFlavorPerMeter      the flavor of the meters whose name starts with the key
 * @param publishMaxGaugeForHistograms whether to send the maximum of a histogram too. By default, yes.
 * @param maxScale                     the highest scale of an exponential histogram. By default 20.
 * @param maxBucketCount               the most buckets of an exponential histogram. By default 160.
 * @param maxBucketsPerMeter           the most buckets of the meters whose name starts with the key
 */
@ConfigurationProperties("micrometros.consumer.exporter.otlp")
public record OtlpExporterProperties(
        String url,
        Duration step,
        @DefaultValue("1s") Duration connectTimeout,
        @DefaultValue("10s") Duration readTimeout,
        Map<String, String> headers,
        @DefaultValue Map<String, String> resourceAttributes,
        CompressionMode compressionMode,
        Integer batchSize,
        TimeUnit baseTimeUnit,
        HistogramFlavor histogramFlavor,
        Map<String, HistogramFlavor> histogramFlavorPerMeter,
        Boolean publishMaxGaugeForHistograms,
        Integer maxScale,
        Integer maxBucketCount,
        Map<String, Integer> maxBucketsPerMeter) {
}
