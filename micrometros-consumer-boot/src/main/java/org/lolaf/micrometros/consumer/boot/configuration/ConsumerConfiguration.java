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

import java.util.TreeMap;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.consumer.boot.monitoring.ConsumerHealthIndicator;
import org.lolaf.micrometros.consumer.exporting.Exporters;
import org.lolaf.micrometros.core.session.HostName;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ConsumerProperties.class)
class ConsumerConfiguration {

    @Bean
    ConsumerSettings consumerSettings(ConsumerProperties properties) {
        return properties.toSettings();
    }

    @Bean
    Exporters exporters(ConsumerSettings settings, ListableBeanFactory beans) {
        return new Exporters(
                new TreeMap<>(beans.getBeansOfType(RegistryFactory.class)), settings.applicationsByExporter());
    }

    /**
     * The consumer's own metrics are exported as those of one more application.
     */
    @Bean
    MeterRegistry healthRegistry(Exporters exporters, @Value("${spring.application.name}") String applicationName) {
        ProducerIdentity consumer = ProducerIdentity.builder()
                .applicationName(applicationName)
                .instanceName(HostName.local())
                .build();
        return exporters.create(consumer, Clock.SYSTEM);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    MicrometrosConsumer consumer(ConsumerSettings settings, Exporters exporters, MeterRegistry healthRegistry) {
        log.info("Micrometros consumes the applications that record in {}", settings.rootDirectory());
        return new MicrometrosConsumer(settings, exporters::create, healthRegistry);
    }

    @Bean
    ConsumerHealthIndicator consumerHealthIndicator(MicrometrosConsumer consumer, ConsumerSettings settings) {
        return new ConsumerHealthIndicator(consumer, settings.rootDirectory());
    }
}
