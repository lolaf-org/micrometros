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
package org.lolaf.micrometros.benchmarks.consumer;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Paths;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.benchmarks.usage.JvmUsage;

/**
 * The consumer in a JVM of its own. It says when it has started, answers the requests it reads, and stops when its
 * standard input closes.
 */
@RequiredArgsConstructor
public final class ConsumerProcess {

    static final String STARTED = "started";

    private static final double DONE = 0;

    private final BenchmarkConsumer consumer;

    private final long heapBeforeConsuming;

    public static void main(String[] args) throws IOException {
        long heapBeforeConsuming = JvmUsage.liveHeapBytes();
        try (BenchmarkConsumer consumer = new BenchmarkConsumer(Paths.get(args[0]), Integer.parseInt(args[1]))) {
            System.out.println(STARTED);
            new ConsumerProcess(consumer, heapBeforeConsuming).answerRequests();
        }
    }

    private void answerRequests() throws IOException {
        BufferedReader requests = new BufferedReader(new InputStreamReader(System.in, UTF_8));
        String request = requests.readLine();
        while (request != null) {
            String[] kindAndArgument = request.split(" ");
            System.out.println(answer(ConsumerRequest.valueOf(kindAndArgument[0]), kindAndArgument));
            request = requests.readLine();
        }
    }

    private double answer(ConsumerRequest request, String[] kindAndArgument) {
        switch (request) {
            case HEALTH_COUNT:
                return consumer.healthCount(kindAndArgument[1]);
            case SCRAPE:
                consumer.scrape();
                return DONE;
            case CPU_NANOS:
                return JvmUsage.cpuNanos();
            case ALLOCATED_BYTES:
                return JvmUsage.allocatedBytes();
            case LIVE_HEAP_BYTES:
                return JvmUsage.liveHeapBytes() - heapBeforeConsuming;
            default:
                throw new IllegalArgumentException("Unknown request " + request);
        }
    }
}
