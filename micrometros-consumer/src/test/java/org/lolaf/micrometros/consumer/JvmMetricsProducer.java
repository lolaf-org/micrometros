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
package org.lolaf.micrometros.consumer;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.core.instrument.binder.system.UptimeMetrics;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * A producer in a JVM of its own, with the metrics of that JVM, which closes when its standard input does.
 */
@UtilityClass
class JvmMetricsProducer {

    static Process start(Path rootDirectory) throws IOException {
        return OtherJvm.start(JvmMetricsProducer.class, rootDirectory);
    }

    static void bindJvmMetrics(MeterRegistry registry) {
        new ClassLoaderMetrics().bindTo(registry);
        new JvmMemoryMetrics().bindTo(registry);
        new JvmThreadMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        new UptimeMetrics().bindTo(registry);
    }

    public static void main(String[] args) throws IOException {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .rootDirectory(Paths.get(args[0]))
                .pollingInterval(Duration.ofMillis(20))
                .build());
        bindJvmMetrics(registry);
        System.in.read();
        registry.close();
    }
}
