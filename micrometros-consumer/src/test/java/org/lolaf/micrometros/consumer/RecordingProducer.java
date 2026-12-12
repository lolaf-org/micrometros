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
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

/**
 * A producer in a JVM of its own, whose threads record from when they are told to until they are told to stop. Its
 * rings are small, to be gone round many times. In a round a thread records once in each meter, always the same
 * value: the meter's number, from one.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class RecordingProducer implements AutoCloseable {

    static final int METERS = 10;

    static final int THREADS = 4;

    static final int RING_CAPACITY = 1024;

    private static final long PAUSE_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    private static final String STARTED = "started";

    private final Process process;

    private final PrintStream requests;

    private final BufferedReader answers;

    /**
     * @param rings fewer than the threads for some to use the shared ring, which drops samples
     */
    static RecordingProducer start(Path rootDirectory, FullRingPolicy policy, int rings) throws IOException {
        Process process = OtherJvm.start(RecordingProducer.class, rootDirectory, policy, rings);
        BufferedReader answers = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF_8));
        String line = answers.readLine();
        if (!STARTED.equals(line)) {
            process.destroyForcibly();
            throw new IllegalStateException("The producer process did not start: " + line);
        }
        return new RecordingProducer(process, new PrintStream(process.getOutputStream(), true, UTF_8), answers);
    }

    void startRecording() {
        requests.println();
    }

    /**
     * @return the rounds its threads made, so the times each meter was recorded
     */
    long stopRecording() throws IOException {
        requests.println();
        return Long.parseLong(answers.readLine());
    }

    /**
     * Once it stopped recording.
     *
     * @return the samples its own timers and distribution summaries say they hold
     */
    long readSampleCount() throws IOException {
        requests.println();
        return Long.parseLong(answers.readLine());
    }

    boolean isAlive() {
        return process.isAlive();
    }

    /**
     * Has the producer close its registry.
     *
     * @return the exit code of its process
     */
    int stop() throws InterruptedException {
        requests.close();
        return process.waitFor();
    }

    @Override
    public void close() {
        process.destroyForcibly();
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("orders")
                .rootDirectory(Paths.get(args[0]))
                .rings(Integer.parseInt(args[2]))
                .ringCapacity(RING_CAPACITY)
                .fullRingPolicy(FullRingPolicy.valueOf(args[1]))
                .snapshotInterval(Duration.ofMillis(100))
                .build());
        AtomicLong rounds = new AtomicLong();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            threads.add(new Thread(() -> rounds.addAndGet(recordUntilInterrupted(registry))));
        }
        System.out.println(STARTED);
        BufferedReader requests = new BufferedReader(new InputStreamReader(System.in, UTF_8));
        requests.readLine();
        threads.forEach(Thread::start);
        requests.readLine();
        for (Thread thread : threads) {
            thread.interrupt();
            thread.join();
        }
        System.out.println(rounds);
        while (requests.readLine() != null) {
            System.out.println(sampleCount(registry));
        }
        registry.close();
    }

    private static long sampleCount(MeterRegistry registry) {
        return registry.get("orders.latency").timers().stream().mapToLong(Timer::count).sum()
                + registry.get("orders.size").summaries().stream().mapToLong(DistributionSummary::count).sum();
    }

    private static long recordUntilInterrupted(MeterRegistry registry) {
        long rounds = 0;
        while (!Thread.currentThread().isInterrupted()) {
            for (int meter = 1; meter <= METERS; meter++) {
                String number = Integer.toString(meter);
                Timer.builder("orders.latency").tag("meter", number).register(registry)
                        .record(meter, TimeUnit.MILLISECONDS);
                DistributionSummary.builder("orders.size").tag("meter", number).register(registry).record(meter);
                Counter.builder("orders.placed").tag("meter", number).register(registry).increment();
            }
            rounds++;
            LockSupport.parkNanos(PAUSE_NANOS);
        }
        return rounds;
    }
}
