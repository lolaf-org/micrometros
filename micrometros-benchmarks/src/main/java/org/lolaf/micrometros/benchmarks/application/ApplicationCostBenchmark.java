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

import org.lolaf.micrometros.benchmarks.meter.Distribution;
import org.lolaf.micrometros.benchmarks.usage.JvmUsage;
import org.lolaf.micrometros.benchmarks.usage.UsageProfiler;

/**
 * What an application of many timers pays for its metrics, recorded at a production rate and scraped. The score is
 * only how long it ran: what it used is reported by {@link UsageProfiler}. Each fork warms up and measures once, so
 * that a heap holds the metrics measured and no others.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 1)
@Measurement(iterations = 1)
@Fork(value = 5, jvmArgs = {"-Xms1g", "-Xmx1g", "-XX:+UseG1GC"})
public class ApplicationCostBenchmark {

    private static final int SAMPLES_PER_SECOND_PER_THREAD = 50_000;

    private static final int SCRAPES = 4;

    private static final double MEBIBYTE = 1 << 20;

    private static final double KIBIBYTE = 1 << 10;

    @Param({"NONE", "PROMETHEUS", "MICROMETROS"})
    MetricsKind metrics;

    @Param({"NONE", "HISTOGRAM", "PERCENTILES"})
    Distribution distribution;

    /**
     * How long the application runs, to warm up, then to be measured.
     */
    @Param("60")
    int seconds;

    private long heapBefore;

    private ApplicationMetrics applicationMetrics;

    private SimulatedApplication application;

    @Setup
    public void startApplication() throws IOException {
        heapBefore = JvmUsage.liveHeapBytes();
        applicationMetrics = metrics.start();
        application = SimulatedApplication.start(
                applicationMetrics.registry(), distribution, SAMPLES_PER_SECOND_PER_THREAD);
    }

    @Benchmark
    public void run() throws InterruptedException {
        long unrecordedBefore = applicationMetrics.unrecordedSamples();
        long cpuBefore = JvmUsage.cpuNanos();
        long consumerCpuBefore = applicationMetrics.consumerCpuNanos();
        long allocatedBefore = JvmUsage.allocatedBytes();
        long start = System.nanoTime();

        runAndScrape();

        double elapsedSeconds = (double) (System.nanoTime() - start) / TimeUnit.SECONDS.toNanos(1);
        long cpu = JvmUsage.cpuNanos() - cpuBefore;
        long consumerCpu = applicationMetrics.consumerCpuNanos() - consumerCpuBefore;
        long allocated = JvmUsage.allocatedBytes() - allocatedBefore;
        long unrecorded = applicationMetrics.unrecordedSamples() - unrecordedBefore;

        UsageProfiler.report("application.cpu", millisPerSecond(cpu, elapsedSeconds), "ms/s");
        UsageProfiler.report("application.allocation", allocated / KIBIBYTE / elapsedSeconds, "KiB/s");
        UsageProfiler.report("consumer.cpu", millisPerSecond(consumerCpu, elapsedSeconds), "ms/s");
        UsageProfiler.report("samples.unrecorded", unrecorded, "#");
    }

    /**
     * Measures the memory last: that takes a garbage collection, and the application gone.
     */
    @TearDown
    public void stopApplication() throws IOException, InterruptedException {
        application.stop();
        UsageProfiler.report("application.heap", (JvmUsage.liveHeapBytes() - heapBefore) / MEBIBYTE, "MiB");
        UsageProfiler.report("consumer.heap", applicationMetrics.consumerHeapBytes() / MEBIBYTE, "MiB");
        UsageProfiler.report("shared.memory", applicationMetrics.sharedMemoryBytes() / MEBIBYTE, "MiB");
        applicationMetrics.close();
    }

    private void runAndScrape() throws InterruptedException {
        for (int scrape = 0; scrape < SCRAPES; scrape++) {
            TimeUnit.MILLISECONDS.sleep(TimeUnit.SECONDS.toMillis(seconds) / SCRAPES);
            applicationMetrics.scrape();
        }
    }

    private static double millisPerSecond(long nanos, double elapsedSeconds) {
        return nanos / elapsedSeconds / TimeUnit.MILLISECONDS.toNanos(1);
    }
}
