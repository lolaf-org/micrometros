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
package org.lolaf.micrometros.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * An application and its consumer in one JVM: the application records, the consumer's thread exports.
 */
@UtilityClass
public class QuickstartExample {

    private static final int ORDERS = 1_000;

    private static final int TIME_TO_READ_MILLIS = 500;

    public static void main(String[] args) throws IOException, InterruptedException {
        Path rootDirectory = Files.createTempDirectory("micrometros-quickstart");
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("shop")
                .rootDirectory(rootDirectory)
                .build());
        ConsoleExporter exporter = new ConsoleExporter();
        try (MicrometrosConsumer consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).build(), exporter, new SimpleMeterRegistry())) {
            consumer.start();

            Orders orders = new Orders(registry);
            for (int order = 0; order < ORDERS; order++) {
                orders.place();
            }

            Thread.sleep(TIME_TO_READ_MILLIS);
            exporter.print();
            registry.close();
        }
    }
}
