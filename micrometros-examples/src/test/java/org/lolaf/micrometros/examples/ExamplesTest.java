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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs every example and checks it shows what its README entry says it shows.
 */
class ExamplesTest {

    @TempDir
    Path rootDirectory;

    private PrintStream originalOutput;

    private ByteArrayOutputStream output;

    @BeforeEach
    void captureOutput() {
        originalOutput = System.out;
        output = new ByteArrayOutputStream();
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreOutput() {
        System.setOut(originalOutput);
        System.out.print(output.toString(StandardCharsets.UTF_8));
    }

    @Test
    void the_quickstart_exports_every_order() throws Exception {
        QuickstartExample.main(new String[0]);

        assertThat(output()).contains(
                "orders_placed_total{application=\"shop\"} 1000.0",
                "orders_latency_seconds_count{application=\"shop\"} 1000",
                "orders_amount_euros_count{application=\"shop\"} 1000");
    }

    @Test
    void the_full_ring_example_keeps_the_newest_or_the_oldest_samples() throws Exception {
        FullRingExample.main(new String[0]);

        assertThat(output()).containsPattern(
                "OVERWRITE_OLDEST +exported 1023, the last being number 3000; lost 1977, dropped 0");
        assertThat(output()).containsPattern(
                "DROP_NEWEST +exported 1024, the last being number 1024; lost 0, dropped 1976");
    }

    @Test
    void the_consumer_example_prints_what_the_application_example_records() throws Exception {
        Thread consumer = start(ConsumerExample::main);
        Thread application = start(ApplicationExample::main);
        try {
            await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                    assertThat(output()).contains("orders_placed_total{application=\"shop\"}"));
        } finally {
            application.interrupt();
            consumer.interrupt();
            application.join();
            consumer.join();
        }
    }

    private Thread start(Example example) {
        Thread thread = new Thread(() -> {
            try {
                example.main(new String[] {rootDirectory.toString()});
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        thread.start();
        return thread;
    }

    private String output() {
        return output.toString(StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    private interface Example {

        void main(String[] args) throws InterruptedException;
    }
}
