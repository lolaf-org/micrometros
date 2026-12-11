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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

import io.micrometer.core.instrument.Timer;

import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * A producer in a JVM of its own, which records then waits to be killed: the death a consumer must detect.
 */
final class ProducerProcess {

    static final int LATENCIES = 3;

    private static final String RECORDED = "recorded";

    private ProducerProcess() {
    }

    /**
     * Returns once the producer has recorded.
     */
    static Process start(Path rootDirectory) throws IOException {
        Process process = OtherJvm.start(ProducerProcess.class, rootDirectory);
        String line = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF_8)).readLine();
        if (!RECORDED.equals(line)) {
            process.destroyForcibly();
            throw new IllegalStateException("The producer process did not record: " + line);
        }
        return process;
    }

    public static void main(String[] args) throws InterruptedException {
        MicrometrosMeterRegistry producer = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .rootDirectory(Paths.get(args[0]))
                .build());
        Timer latency = producer.timer("orders.latency");
        for (int sample = 0; sample < LATENCIES; sample++) {
            latency.record(Duration.ofMillis(10));
        }
        System.out.println(RECORDED);
        System.out.flush();
        Thread.sleep(Long.MAX_VALUE);
    }
}
