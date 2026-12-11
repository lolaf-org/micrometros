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

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.ipc.http.HttpUrlConnectionSender;
import io.micrometer.registry.otlp.OtlpHttpMetricsSender;
import io.micrometer.registry.otlp.OtlpMeterRegistry;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * Sends the meters of each producer on their own, under its name.
 */
@RequiredArgsConstructor
final class OtlpExporter implements RegistryFactory {

    private final OtlpExporterProperties properties;

    @Override
    public MeterRegistry create(ProducerIdentity identity, Clock sampleClock) {
        return OtlpMeterRegistry.builder(new ProducerOtlpConfig(properties, identity))
                .clock(sampleClock)
                .metricsSender(new OtlpHttpMetricsSender(
                        new HttpUrlConnectionSender(properties.connectTimeout(), properties.readTimeout())))
                .build();
    }
}
