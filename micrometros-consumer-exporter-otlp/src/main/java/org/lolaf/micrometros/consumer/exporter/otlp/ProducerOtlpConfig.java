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
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import io.micrometer.registry.otlp.AggregationTemporality;
import io.micrometer.registry.otlp.CompressionMode;
import io.micrometer.registry.otlp.HistogramFlavor;
import io.micrometer.registry.otlp.OtlpConfig;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * How one producer's meters are sent.
 */
@RequiredArgsConstructor
final class ProducerOtlpConfig implements OtlpConfig {

    private final OtlpExporterProperties properties;

    private final ProducerIdentity identity;

    @Override
    public String get(String key) {
        return null;
    }

    /**
     * The producer's, never those the environment gives the consumer, which is another service.
     */
    @Override
    public Map<String, String> resourceAttributes() {
        Map<String, String> attributes = new HashMap<>();
        attributes.put("service.name", identity.applicationName());
        attributes.put("service.instance.id", identity.instanceName());
        attributes.putAll(identity.attributes());
        attributes.putAll(properties.resourceAttributes());
        return attributes;
    }

    /**
     * Not a setting: the delta one needs a clock that follows the sending, where the consumer's follows the samples.
     */
    @Override
    public AggregationTemporality aggregationTemporality() {
        return AggregationTemporality.CUMULATIVE;
    }

    @Override
    public String url() {
        return orDefault(properties.url(), OtlpConfig.super::url);
    }

    @Override
    public Duration step() {
        return orDefault(properties.step(), OtlpConfig.super::step);
    }

    @Override
    public Map<String, String> headers() {
        return orDefault(properties.headers(), OtlpConfig.super::headers);
    }

    @Override
    public CompressionMode compressionMode() {
        return orDefault(properties.compressionMode(), OtlpConfig.super::compressionMode);
    }

    @Override
    public int batchSize() {
        return orDefault(properties.batchSize(), OtlpConfig.super::batchSize);
    }

    @Override
    public TimeUnit baseTimeUnit() {
        return orDefault(properties.baseTimeUnit(), OtlpConfig.super::baseTimeUnit);
    }

    @Override
    public HistogramFlavor histogramFlavor() {
        return orDefault(properties.histogramFlavor(), OtlpConfig.super::histogramFlavor);
    }

    @Override
    public Map<String, HistogramFlavor> histogramFlavorPerMeter() {
        return orDefault(properties.histogramFlavorPerMeter(), OtlpConfig.super::histogramFlavorPerMeter);
    }

    @Override
    public boolean publishMaxGaugeForHistograms() {
        return orDefault(properties.publishMaxGaugeForHistograms(), OtlpConfig.super::publishMaxGaugeForHistograms);
    }

    @Override
    public int maxScale() {
        return orDefault(properties.maxScale(), OtlpConfig.super::maxScale);
    }

    @Override
    public int maxBucketCount() {
        return orDefault(properties.maxBucketCount(), OtlpConfig.super::maxBucketCount);
    }

    @Override
    public Map<String, Integer> maxBucketsPerMeter() {
        return orDefault(properties.maxBucketsPerMeter(), OtlpConfig.super::maxBucketsPerMeter);
    }

    private static <T> T orDefault(T value, Supplier<T> defaultValue) {
        return value == null ? defaultValue.get() : value;
    }
}
