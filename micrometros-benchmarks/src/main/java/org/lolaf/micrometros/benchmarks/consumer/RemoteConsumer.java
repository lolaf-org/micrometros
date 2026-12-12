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
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The consumer in a process of its own, as the benchmark sees it.
 */
public final class RemoteConsumer implements AutoCloseable {

    /**
     * The processors the consumer runs on, so that it takes none from the threads measured. Without it, those of
     * the benchmark.
     */
    private static final String CPUS_VARIABLE = "BENCHMARK_CONSUMER_CPUS";

    private static final long STOP_TIMEOUT_SECONDS = 30;

    private final Process process;

    private final PrintStream requests;

    private final BufferedReader answers;

    private RemoteConsumer(Process process) {
        this.process = process;
        this.requests = new PrintStream(process.getOutputStream(), true, UTF_8);
        this.answers = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF_8));
    }

    static RemoteConsumer start(Path rootDirectory, int recorders) {
        try {
            RemoteConsumer consumer = new RemoteConsumer(new ProcessBuilder(command(rootDirectory, recorders))
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start());
            consumer.awaitStarted();
            return consumer;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot start the consumer process", e);
        }
    }

    /**
     * @return the value of a counter of the consumer's health registry, whatever its tags
     */
    public double healthCount(String counter) {
        return ask(ConsumerRequest.HEALTH_COUNT + " " + counter);
    }

    /**
     * @return the samples lost, dropped or expired since the start
     */
    public long unrecordedSamples() {
        return (long) (healthCount("micrometros.consumer.samples.lost")
                + healthCount("micrometros.consumer.samples.dropped")
                + healthCount("micrometros.consumer.samples.expired"));
    }

    /**
     * Has the target registries produce what Prometheus would read.
     */
    public void scrape() {
        ask(ConsumerRequest.SCRAPE.name());
    }

    public long cpuNanos() {
        return (long) ask(ConsumerRequest.CPU_NANOS.name());
    }

    public long allocatedBytes() {
        return (long) ask(ConsumerRequest.ALLOCATED_BYTES.name());
    }

    /**
     * @return the heap its process holds because of what it consumed
     */
    public long liveHeapBytes() {
        return (long) ask(ConsumerRequest.LIVE_HEAP_BYTES.name());
    }

    /**
     * Returns once the consumer has stopped.
     */
    @Override
    public void close() {
        requests.close();
        try {
            if (!process.waitFor(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private static List<String> command(Path rootDirectory, int recorders) {
        List<String> command = new ArrayList<>();
        String cpus = System.getenv(CPUS_VARIABLE);
        if (cpus != null && !cpus.isEmpty()) {
            command.addAll(List.of("taskset", "-c", cpus));
        }
        command.addAll(List.of(
                Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                "-XX:+UseG1GC",
                "-cp", System.getProperty("java.class.path"),
                ConsumerProcess.class.getName(),
                rootDirectory.toString(),
                Integer.toString(recorders)));
        return command;
    }

    private void awaitStarted() throws IOException {
        String line = answers.readLine();
        if (!ConsumerProcess.STARTED.equals(line)) {
            process.destroyForcibly();
            throw new IllegalStateException("The consumer process did not start: " + line);
        }
    }

    private double ask(String request) {
        requests.println(request);
        try {
            String answer = answers.readLine();
            if (answer == null) {
                throw new IllegalStateException("The consumer process stopped before answering " + request);
            }
            return Double.parseDouble(answer);
        } catch (IOException e) {
            throw new UncheckedIOException("No answer from the consumer process", e);
        }
    }
}
