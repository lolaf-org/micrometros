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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.github.valfirst.slf4jtest.LoggingEvent;
import com.github.valfirst.slf4jtest.TestLoggerFactory;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.slf4j.event.Level;

class ExportersTest {

    private Map<String, RegistryFactory> available;

    private Map<String, List<String>> applications;

    private Map<String, String> exporterByApplication;

    @BeforeEach
    void setUp() {
        TestLoggerFactory.clearAll();
        available = new LinkedHashMap<>();
        applications = new HashMap<>();
        exporterByApplication = new HashMap<>();
    }

    @Test
    void an_exporter_exports_every_application_by_default() {
        available("otlp");

        start("orders", "billing");

        assertThat(exporterByApplication).isEqualTo(Map.of("orders", "otlp", "billing", "otlp"));
        assertThat(problems()).isEmpty();
    }

    @Test
    void each_application_goes_to_the_exporter_it_matches() {
        available("otlp", "prometheus");
        applications.put("otlp", List.of("orders", "billing-*"));
        applications.put("prometheus", List.of("*-batch"));

        start("orders", "billing-api", "stock-batch");

        assertThat(exporterByApplication)
                .isEqualTo(Map.of("orders", "otlp", "billing-api", "otlp", "stock-batch", "prometheus"));
        assertThat(problems()).isEmpty();
    }

    @Test
    void an_application_two_exporters_match_goes_to_the_first_with_an_error() {
        available("otlp", "prometheus");
        applications.put("otlp", List.of("orders"));

        start("orders", "billing");

        assertThat(exporterByApplication).isEqualTo(Map.of("orders", "otlp", "billing", "prometheus"));
        assertThat(problems()).containsExactly(tuple(Level.ERROR,
                "Several exporters match the application orders: otlp, prometheus. Only otlp exports it. Either keep one"
                        + " exporter, or set the applications of each so that only one matches"));
    }

    @Test
    void an_application_no_exporter_matches_is_discarded_with_a_warning() {
        available("otlp");
        applications.put("otlp", List.of("orders"));

        MeterRegistry billing = exporters().create(identity("billing"), Clock.SYSTEM);

        billing.counter("requests").increment();
        assertThat(billing.get("requests").counter().count()).isZero();
        assertThat(exporterByApplication).isEmpty();
        assertThat(problems()).containsExactly(tuple(Level.WARN,
                "No exporter matches the application billing: what it records is discarded"));
    }

    @Test
    void an_exporter_given_no_application_exports_none() {
        available("otlp", "prometheus");
        applications.put("otlp", List.of());

        start("orders");

        assertThat(exporterByApplication).isEqualTo(Map.of("orders", "prometheus"));
        assertThat(problems()).isEmpty();
    }

    @Test
    void only_the_star_is_special_in_a_pattern() {
        available("otlp");
        applications.put("otlp", List.of("orders.v1", "a*c"));

        start("orders.v1", "ordersXv1", "abc", "ac", "abcd", "ORDERS.v1");

        assertThat(exporterByApplication).containsOnlyKeys("orders.v1", "abc", "ac");
    }

    @Test
    void no_exporter_is_warned_of() {
        exporters();

        assertThat(problems()).containsExactly(tuple(Level.WARN,
                "Micrometros has no exporter: what the applications record is read, then discarded"));
    }

    @Test
    void settings_of_an_exporter_that_is_not_there_are_warned_of() {
        available("otlp");
        applications.put("prometheus", List.of("*"));

        exporters();

        assertThat(problems()).containsExactly(tuple(Level.WARN,
                "Micrometros has settings for an exporter prometheus, but no exporter of that name"));
    }

    private void available(String... names) {
        for (String name : names) {
            available.put(name, (identity, sampleClock) -> {
                exporterByApplication.put(identity.applicationName(), name);
                return new SimpleMeterRegistry();
            });
        }
    }

    private Exporters exporters() {
        return new Exporters(available, applications);
    }

    private void start(String... applicationNames) {
        Exporters exporters = exporters();
        for (String applicationName : applicationNames) {
            exporters.create(identity(applicationName), Clock.SYSTEM);
        }
    }

    private static ProducerIdentity identity(String applicationName) {
        return ProducerIdentity.builder().applicationName(applicationName).instanceName("host1").build();
    }

    private static List<Tuple> problems() {
        return TestLoggerFactory.getAllLoggingEvents().stream()
                .filter(event -> event.getLevel().toInt() >= Level.WARN.toInt())
                .map(ExportersTest::levelAndMessage)
                .collect(Collectors.toList());
    }

    private static Tuple levelAndMessage(LoggingEvent event) {
        return tuple(event.getLevel(), event.getFormattedMessage());
    }
}
