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

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The exporter's settings.
 *
 * @param path             the path Prometheus scrapes, for every application
 * @param step             how long a maximum or a percentile looks back: best near the scrape interval
 * @param descriptions     whether to send the meters' descriptions
 * @param applicationLabel the label holding the application's name
 * @param instanceLabel    the label holding the application's instance name
 * @param attributeLabels  the applications' attributes to make labels of every metric; all are in target_info
 * @param labels           labels of every application, which replace those above
 */
@ConfigurationProperties("micrometros.consumer.exporter.prometheus")
public record PrometheusExporterProperties(
        @DefaultValue("/metrics") String path,
        @DefaultValue("1m") Duration step,
        @DefaultValue("true") boolean descriptions,
        @DefaultValue("application") String applicationLabel,
        @DefaultValue("instance") String instanceLabel,
        @DefaultValue List<String> attributeLabels,
        @DefaultValue Map<String, String> labels) {
}
