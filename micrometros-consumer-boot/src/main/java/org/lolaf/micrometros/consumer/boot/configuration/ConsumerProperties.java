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
package org.lolaf.micrometros.consumer.boot.configuration;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.ConsumerSettings.ConsumerSettingsBuilder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The consumer's settings, with the library's defaults.
 *
 * @param rootDirectory            the directory every application records in. They and this consumer must be given
 *                                 the same one: an application given another is never found. By default, theirs.
 * @param maxSampleAge             beyond it a sample is discarded rather than counted at the wrong time
 * @param sessionDiscoveryInterval how often the root directory is searched for applications that started or ended
 * @param recorders                the threads that record into the exported meters, for applications one thread
 *                                 cannot keep up with
 * @param dispatchRingCapacity     the samples that can wait for each recorder, a power of two; unused with one
 *                                 recorder
 * @param idleStrategy             how the consumer waits when it finds nothing to read
 * @param exporter                 the settings of each exporter, by its name
 */
@ConfigurationProperties("micrometros.consumer")
public record ConsumerProperties(
        Path rootDirectory,
        @DefaultValue("1m") Duration maxSampleAge,
        @DefaultValue("100ms") Duration sessionDiscoveryInterval,
        @DefaultValue("1") int recorders,
        @DefaultValue("16384") int dispatchRingCapacity,
        @NestedConfigurationProperty @DefaultValue IdleStrategyProperties idleStrategy,
        @DefaultValue Map<String, ExporterProperties> exporter) {

    public ConsumerSettings toSettings() {
        ConsumerSettingsBuilder settings = ConsumerSettings.builder()
                .maxSampleAge(maxSampleAge)
                .sessionDiscoveryInterval(sessionDiscoveryInterval)
                .recorders(recorders)
                .dispatchRingCapacity(dispatchRingCapacity)
                .idleStrategy(idleStrategy::create);
        exporter.forEach((name, properties) -> settings.exporterApplications(name, properties.applications()));
        if (rootDirectory != null) {
            settings.rootDirectory(rootDirectory);
        }
        return settings.build();
    }
}
