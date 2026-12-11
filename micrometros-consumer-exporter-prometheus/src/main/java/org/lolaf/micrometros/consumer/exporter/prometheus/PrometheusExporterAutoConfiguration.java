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

import org.lolaf.micrometros.consumer.exporter.prometheus.scrape.ScrapeHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Adds the exporter named prometheus to the consumer application.
 */
@AutoConfiguration
@EnableConfigurationProperties(PrometheusExporterProperties.class)
public class PrometheusExporterAutoConfiguration {

    @Bean("prometheus")
    PrometheusExporter prometheusExporter(PrometheusExporterProperties properties) {
        return new PrometheusExporter(properties);
    }

    @Bean
    RouterFunction<ServerResponse> prometheusScrapePage(
            PrometheusExporter exporter, PrometheusExporterProperties properties) {
        return RouterFunctions.route()
                .GET(properties.path(), new ScrapeHandler(exporter::scrape))
                .build();
    }
}
