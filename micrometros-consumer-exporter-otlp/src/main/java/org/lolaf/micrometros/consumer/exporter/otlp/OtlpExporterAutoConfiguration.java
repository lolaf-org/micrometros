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

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Adds the exporter named otlp to the consumer application.
 */
@AutoConfiguration
@EnableConfigurationProperties(OtlpExporterProperties.class)
public class OtlpExporterAutoConfiguration {

    @Bean("otlp")
    RegistryFactory otlpExporter(OtlpExporterProperties properties) {
        return new OtlpExporter(properties);
    }
}
