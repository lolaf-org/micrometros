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

import java.nio.file.Path;
import java.nio.file.Paths;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.core.session.RootDirectory;

/**
 * The consumer alone in its JVM: it prints the metrics of every application that records in the root directory,
 * whichever starts first. Runs until it is stopped.
 */
@UtilityClass
public class ConsumerExample {

    private static final int MILLIS_BETWEEN_PAGES = 2_000;

    /**
     * @param args the root directory, or nothing for the default one
     */
    public static void main(String[] args) throws InterruptedException {
        Path rootDirectory = args.length > 0 ? Paths.get(args[0]) : RootDirectory.byDefault();
        ConsoleExporter exporter = new ConsoleExporter();
        MicrometrosConsumer consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).build(), exporter, new SimpleMeterRegistry());
        Runtime.getRuntime().addShutdownHook(new Thread(consumer::close));
        consumer.start();

        System.out.println("Reading the applications that record in " + rootDirectory);
        while (true) {
            Thread.sleep(MILLIS_BETWEEN_PAGES);
            exporter.print();
        }
    }
}
