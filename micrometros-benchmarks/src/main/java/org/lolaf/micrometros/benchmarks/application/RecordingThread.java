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

import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import io.micrometer.core.instrument.Timer;

import org.lolaf.micrometros.benchmarks.record.Samples;

/**
 * An application's thread, which records at a fixed rate into timers drawn at random.
 */
final class RecordingThread extends Thread {

    private static final long INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    /**
     * A power of two, large enough that the timers come in no order the processor can learn.
     */
    private static final int DRAWN_TIMERS = 1 << 16;

    private final Timer[] drawnTimers;

    private final int samplesPerInterval;

    private final Samples samples;

    private volatile long sentSamples;

    private volatile boolean running;

    RecordingThread(List<Timer> timers, int samplesPerSecond, long seed) {
        super("application-" + seed);
        this.drawnTimers = new Timer[DRAWN_TIMERS];
        SplittableRandom random = new SplittableRandom(seed);
        for (int draw = 0; draw < DRAWN_TIMERS; draw++) {
            drawnTimers[draw] = timers.get(random.nextInt(timers.size()));
        }
        this.samplesPerInterval = (int) (samplesPerSecond * INTERVAL_NANOS / TimeUnit.SECONDS.toNanos(1));
        this.samples = new Samples();
        this.sentSamples = 0;
        this.running = true;
        setDaemon(true);
    }

    @Override
    public void run() {
        int draw = 0;
        long nextInterval = System.nanoTime();
        while (running) {
            for (int sample = 0; sample < samplesPerInterval; sample++) {
                drawnTimers[draw++ & (DRAWN_TIMERS - 1)].record(samples.next(), TimeUnit.NANOSECONDS);
            }
            sentSamples += samplesPerInterval;
            nextInterval += INTERVAL_NANOS;
            LockSupport.parkNanos(nextInterval - System.nanoTime());
        }
    }

    long sentSamples() {
        return sentSamples;
    }

    void stopRecording() throws InterruptedException {
        running = false;
        join();
    }
}
