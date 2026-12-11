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
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.benchmarks.consumer.JvmUsage;
import org.lolaf.micrometros.benchmarks.meter.Distribution;

/**
 * Measures an application of many timers, recorded at a production rate and scraped, and appends one line to a CSV
 * file. One run per JVM, so that a heap holds the metrics measured and no others.
 */
@RequiredArgsConstructor
public final class ApplicationCost {

    private static final String HEADER = "metrics,distribution,application heap MiB,shared memory MiB,"
            + "consumer heap MiB,application cpu ms/s,consumer cpu ms/s,application allocation KiB/s,unrecorded at start,"
            + "unrecorded after";

    private static final int SAMPLES_PER_SECOND_PER_THREAD = 50_000;

    private static final int SCRAPES = 4;

    private static final double MEBIBYTE = 1 << 20;

    private static final double KIBIBYTE = 1 << 10;

    private final MetricsKind metricsKind;

    private final Distribution distribution;

    private final int seconds;

    public static void main(String[] args) throws IOException, InterruptedException {
        MetricsKind metricsKind = MetricsKind.valueOf(args[0]);
        Distribution distribution = Distribution.valueOf(args[1]);
        int seconds = Integer.parseInt(args[2]);
        String line = new ApplicationCost(metricsKind, distribution, seconds).measure();
        new CsvFile(args[3], HEADER).append(line);
    }

    private String measure() throws IOException, InterruptedException {
        long heapBefore = JvmUsage.liveHeapBytes();
        try (ApplicationMetrics metrics = metricsKind.start()) {
            SimulatedApplication application = SimulatedApplication.start(
                    metrics.registry(), distribution, SAMPLES_PER_SECOND_PER_THREAD);
            runAndScrape(metrics);
            long unrecordedAtStart = metrics.unrecordedSamples();
            long cpuBefore = JvmUsage.cpuNanos();
            long consumerCpuBefore = metrics.consumerCpuNanos();
            long allocatedBefore = JvmUsage.allocatedBytes();
            long start = System.nanoTime();
            runAndScrape(metrics);
            double elapsedSeconds = (double) (System.nanoTime() - start) / TimeUnit.SECONDS.toNanos(1);
            long cpu = JvmUsage.cpuNanos() - cpuBefore;
            long consumerCpu = metrics.consumerCpuNanos() - consumerCpuBefore;
            long allocated = JvmUsage.allocatedBytes() - allocatedBefore;
            long unrecorded = metrics.unrecordedSamples() - unrecordedAtStart;
            application.stop();
            return String.format(Locale.ROOT, "%s,%s,%.1f,%.1f,%.1f,%.2f,%.2f,%.0f,%d,%d",
                    metricsKind,
                    distribution,
                    (JvmUsage.liveHeapBytes() - heapBefore) / MEBIBYTE,
                    metrics.sharedMemoryBytes() / MEBIBYTE,
                    metrics.consumerHeapBytes() / MEBIBYTE,
                    millisPerSecond(cpu, elapsedSeconds),
                    millisPerSecond(consumerCpu, elapsedSeconds),
                    allocated / KIBIBYTE / elapsedSeconds,
                    unrecordedAtStart,
                    unrecorded);
        }
    }

    private void runAndScrape(ApplicationMetrics metrics) throws InterruptedException {
        for (int scrape = 0; scrape < SCRAPES; scrape++) {
            TimeUnit.MILLISECONDS.sleep(TimeUnit.SECONDS.toMillis(seconds) / SCRAPES);
            metrics.scrape();
        }
    }

    private static double millisPerSecond(long nanos, double elapsedSeconds) {
        return nanos / elapsedSeconds / TimeUnit.MILLISECONDS.toNanos(1);
    }
}
