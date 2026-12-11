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
package org.lolaf.micrometros.consumer.exporting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;

import lombok.Value;
import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * Gives each application to the one exporter its name matches.
 */
@Slf4j
public final class Exporters {

    private static final List<String> EVERY_APPLICATION = List.of("*");

    private final List<Exporter> exporters;

    /**
     * @param exporters    by name; the first that matches an application exports it
     * @param applications the patterns of the applications each exports, by its name
     */
    public Exporters(Map<String, RegistryFactory> exporters, Map<String, List<String>> applications) {
        this.exporters = new ArrayList<>();
        exporters.forEach((name, factory) -> this.exporters.add(new Exporter(
                name, factory, new ApplicationMatcher(applications.getOrDefault(name, EVERY_APPLICATION)))));
        this.exporters.forEach(exporter ->
                log.info("Micrometros exports with {} the applications {}", exporter.name(), exporter.applications()));
        if (exporters.isEmpty()) {
            log.warn("Micrometros has no exporter: what the applications record is read, then discarded");
        }
        applications.keySet().stream().filter(name -> !exporters.containsKey(name)).forEach(name ->
                log.warn("Micrometros has settings for an exporter {}, but no exporter of that name", name));
    }

    /**
     * An application no exporter matches has a registry that discards what it is given, as its samples must be read
     * all the same.
     */
    public MeterRegistry create(ProducerIdentity identity, Clock sampleClock) {
        String application = identity.applicationName();
        List<Exporter> matching = exporters.stream()
                .filter(exporter -> exporter.applications().matches(application))
                .collect(Collectors.toList());
        if (matching.isEmpty()) {
            log.warn("No exporter matches the application {}: what it records is discarded", application);
            return new CompositeMeterRegistry(sampleClock);
        }
        Exporter exporter = matching.get(0);
        if (matching.size() > 1) {
            log.error("Several exporters match the application {}: {}. Only {} exports it. Either keep one exporter, or"
                    + " set the applications of each so that only one matches",
                    application, names(matching), exporter.name());
        }
        return exporter.factory().create(identity, sampleClock);
    }

    private static String names(List<Exporter> exporters) {
        return exporters.stream().map(Exporter::name).collect(Collectors.joining(", "));
    }

    @Value
    private static class Exporter {

        String name;
        RegistryFactory factory;
        ApplicationMatcher applications;
    }
}
