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
package org.lolaf.micrometros.benchmarks.application;

import java.util.ArrayList;
import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.benchmarks.meter.Distribution;

/**
 * An application of many timers, whose threads record at a fixed rate.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class SimulatedApplication {

    static final int THREADS = 4;

    private static final int TIMERS = 1_000;

    private final List<RecordingThread> threads;

    static SimulatedApplication start(MeterRegistry registry, Distribution distribution, int samplesPerSecondPerThread) {
        List<Timer> timers = registerTimers(registry, distribution);
        List<RecordingThread> threads = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            threads.add(new RecordingThread(timers, samplesPerSecondPerThread, thread));
        }
        threads.forEach(Thread::start);
        return new SimulatedApplication(threads);
    }

    long sentSamples() {
        return threads.stream().mapToLong(RecordingThread::sentSamples).sum();
    }

    /**
     * Returns once no thread records, and forgets the timers, which then stay in memory for the registry alone.
     */
    void stop() throws InterruptedException {
        for (RecordingThread thread : threads) {
            thread.stopRecording();
        }
        threads.clear();
    }

    private static List<Timer> registerTimers(MeterRegistry registry, Distribution distribution) {
        List<Timer> timers = new ArrayList<>();
        for (int route = 0; route < TIMERS; route++) {
            timers.add(distribution.applyTo(Timer.builder("orders.latency").tag("route", "/orders/" + route))
                    .register(registry));
        }
        return timers;
    }
}
