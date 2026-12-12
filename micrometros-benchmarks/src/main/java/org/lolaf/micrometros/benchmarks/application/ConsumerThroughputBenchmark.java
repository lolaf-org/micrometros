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

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

import org.lolaf.micrometros.benchmarks.consumer.Deployment;
import org.lolaf.micrometros.benchmarks.consumer.RemoteConsumer;
import org.lolaf.micrometros.benchmarks.meter.Distribution;
import org.lolaf.micrometros.benchmarks.usage.UsageProfiler;

/**
 * How many samples a consumer sustains as it is sent more and more, and whether its reader or its recorders saturate
 * first. The score is only how long it ran: the measurements are reported by {@link UsageProfiler}.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 1)
@Measurement(iterations = 3)
@Fork(value = 1, jvmArgs = "-XX:+UseG1GC")
public class ConsumerThroughputBenchmark {

    private static final double MILLION = 1_000_000;

    private static final double KIBIBYTE = 1 << 10;

    @Param({"NONE", "HISTOGRAM", "PERCENTILES"})
    Distribution distribution;

    @Param({"1", "2", "4"})
    int recorders;

    @Param({"500000", "1000000", "2000000", "4000000"})
    int samplesPerSecondPerThread;

    /**
     * Large, so that only a consumer that cannot keep up loses samples, and not one that parks for long.
     */
    @Param("65536")
    int ringCapacity;

    @Param("5")
    int seconds;

    private Deployment deployment;

    private SimulatedApplication application;

    @Setup
    public void startApplication() throws IOException {
        deployment = Deployment.start(recorders, settings -> settings.ringCapacity(ringCapacity));
        application = SimulatedApplication.start(deployment.registry(), distribution, samplesPerSecondPerThread);
    }

    @Benchmark
    public void run() throws InterruptedException {
        Reading before = new Reading(application, deployment.consumer());
        TimeUnit.SECONDS.sleep(seconds);
        report(before, new Reading(application, deployment.consumer()));
    }

    @TearDown
    public void stopApplication() throws IOException, InterruptedException {
        application.stop();
        deployment.close();
    }

    private void report(Reading before, Reading after) {
        double elapsed = (after.nanos - before.nanos) / (double) TimeUnit.SECONDS.toNanos(1);
        double sent = after.sent - before.sent;
        double lost = after.lost - before.lost;
        UsageProfiler.report("samples.sent", sent / elapsed / MILLION, "M/s");
        UsageProfiler.report("samples.recorded", (sent - lost) / elapsed / MILLION, "M/s");
        UsageProfiler.report("samples.lost", 100 * lost / sent, "%");
        UsageProfiler.report("reader.busy", 100 * (after.readerBusy - before.readerBusy) / elapsed, "%");
        UsageProfiler.report("reader.blocked", 100 * (after.readerBlocked - before.readerBlocked) / elapsed, "%");
        UsageProfiler.report(
                "recorders.busy", 100 * (after.recordersBusy - before.recordersBusy) / elapsed / recorders, "%");
        UsageProfiler.report("consumer.cpu",
                (after.cpuNanos - before.cpuNanos) / elapsed / TimeUnit.MILLISECONDS.toNanos(1), "ms/s");
        UsageProfiler.report("consumer.allocation",
                (after.allocatedBytes - before.allocatedBytes) / elapsed / KIBIBYTE, "KiB/s");
    }

    /**
     * The counts of both sides at one time.
     */
    private static final class Reading {

        private final long nanos;
        private final long sent;
        private final long lost;
        private final double readerBusy;
        private final double readerBlocked;
        private final double recordersBusy;
        private final long cpuNanos;
        private final long allocatedBytes;

        private Reading(SimulatedApplication application, RemoteConsumer consumer) {
            this.nanos = System.nanoTime();
            this.sent = application.sentSamples();
            this.lost = consumer.unrecordedSamples();
            this.readerBusy = consumer.healthCount("micrometros.consumer.reader.busy");
            this.readerBlocked = consumer.healthCount("micrometros.consumer.reader.blocked");
            this.recordersBusy = consumer.healthCount("micrometros.consumer.recorder.busy");
            this.cpuNanos = consumer.cpuNanos();
            this.allocatedBytes = consumer.allocatedBytes();
        }
    }
}
