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

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.session.RootDirectory;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * An application alone in its JVM, read by {@link ConsumerExample} or by the consumer application: it neither keeps
 * histograms nor exports anything. Runs until it is stopped.
 */
@UtilityClass
public class ApplicationExample {

    private static final int MILLIS_BETWEEN_ORDERS = 10;

    /**
     * @param args the root directory, or nothing for the default one
     */
    public static void main(String[] args) throws InterruptedException {
        Path rootDirectory = args.length > 0 ? Paths.get(args[0]) : RootDirectory.byDefault();
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("shop")
                .rootDirectory(rootDirectory)
                .build());
        Runtime.getRuntime().addShutdownHook(new Thread(registry::close));

        System.out.println("Recording orders in " + rootDirectory);
        Orders orders = new Orders(registry);
        while (true) {
            orders.place();
            Thread.sleep(MILLIS_BETWEEN_ORDERS);
        }
    }
}
