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

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.idling.BackoffIdleStrategy;
import org.lolaf.micrometros.consumer.idling.FixedIdleStrategy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class ConsumerPropertiesTest {

    @Test
    void the_defaults_are_the_library_s() {
        ConsumerSettings library = ConsumerSettings.builder().build();

        ConsumerSettings settings = settings();

        assertThat(settings).usingRecursiveComparison().ignoringFields("idleStrategy").isEqualTo(library);
        assertThat(settings.idleStrategy().get())
                .usingRecursiveComparison()
                .isEqualTo(library.idleStrategy().get());
        assertThat(settings("idle-strategy.type=backoff").idleStrategy().get())
                .usingRecursiveComparison()
                .isEqualTo(new BackoffIdleStrategy());
    }

    @Test
    void every_property_reaches_the_settings() {
        ConsumerSettings settings = settings(
                "root-directory=/somewhere/else",
                "max-sample-age=10s",
                "session-discovery-interval=1s",
                "recorders=3",
                "dispatch-ring-capacity=1024",
                "exporter.otlp.url=http://collector",
                "exporter.otlp.applications=orders,billing-*");

        assertThat(settings.rootDirectory()).isEqualTo(Paths.get("/somewhere/else"));
        assertThat(settings.maxSampleAge()).isEqualTo(Duration.ofSeconds(10));
        assertThat(settings.sessionDiscoveryInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(settings.recorders()).isEqualTo(3);
        assertThat(settings.dispatchRingCapacity()).isEqualTo(1024);
        assertThat(settings.applicationsByExporter())
                .isEqualTo(Map.of("otlp", List.of("orders", "billing-*")));
    }

    @Test
    void every_property_reaches_the_idle_strategy() {
        assertThat(settings("idle-strategy.fixed.park=7ms").idleStrategy().get())
                .usingRecursiveComparison()
                .isEqualTo(new FixedIdleStrategy(Duration.ofMillis(7)));
        assertThat(settings(
                "idle-strategy.type=backoff",
                "idle-strategy.backoff.max-spins=1",
                "idle-strategy.backoff.max-yields=2",
                "idle-strategy.backoff.min-park=3ms",
                "idle-strategy.backoff.max-park=4ms").idleStrategy().get())
                .usingRecursiveComparison()
                .isEqualTo(new BackoffIdleStrategy(1, 2, Duration.ofMillis(3), Duration.ofMillis(4)));
    }

    @Test
    void each_thread_has_an_idle_strategy_of_its_own() {
        ConsumerSettings settings = settings("idle-strategy.type=backoff");

        assertThat(settings.idleStrategy().get()).isNotSameAs(settings.idleStrategy().get());
    }

    private static ConsumerSettings settings(String... properties) {
        ConsumerSettings[] settings = new ConsumerSettings[1];
        String[] prefixed = new String[properties.length];
        for (int rank = 0; rank < properties.length; rank++) {
            prefixed[rank] = "micrometros.consumer." + properties[rank];
        }
        new ApplicationContextRunner()
                .withUserConfiguration(PropertiesOnly.class)
                .withPropertyValues(prefixed)
                .run(context -> settings[0] = context.getBean(ConsumerProperties.class).toSettings());
        return settings[0];
    }

    @Configuration
    @EnableConfigurationProperties(ConsumerProperties.class)
    static class PropertiesOnly {
    }
}
