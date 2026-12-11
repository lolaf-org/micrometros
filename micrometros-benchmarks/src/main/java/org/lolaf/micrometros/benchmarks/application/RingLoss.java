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

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.benchmarks.consumer.ConsumerPlace;
import org.lolaf.micrometros.benchmarks.consumer.Deployment;
import org.lolaf.micrometros.benchmarks.consumer.RunningConsumer;
import org.lolaf.micrometros.benchmarks.meter.Distribution;

/**
 * Measures the samples lost by the capacity of the rings and the rate of each thread, the consumer being in
 * another process and scraped, and appends them to a CSV file: which capacity loses none.
 */
@UtilityClass
public class RingLoss {

    private static final String HEADER = "distribution,samples/s per thread,ring capacity,shared memory MiB,"
            + "samples/s sent,lost at start,lost after,lost after %,consumer cpu ms/s";

    private static final int[] RATES = {10_000, 100_000, 1_000_000};

    private static final int[] CAPACITIES = {1 << 10, 1 << 11, 1 << 12, 1 << 13, 1 << 14, 1 << 15, 1 << 16};

    private static final int WARM_UP_SECONDS = 4;

    private static final int SCRAPES = 2;

    private static final double MEBIBYTE = 1 << 20;

    public static void main(String[] args) throws IOException, InterruptedException {
        Distribution distribution = Distribution.valueOf(args[0]);
        int seconds = Integer.parseInt(args[1]);
        CsvFile file = new CsvFile(args[2], HEADER);
        for (int rate : RATES) {
            for (int capacity : CAPACITIES) {
                file.append(measure(distribution, rate, capacity, seconds));
            }
        }
    }

    private static String measure(Distribution distribution, int rate, int capacity, int seconds)
            throws IOException, InterruptedException {
        try (Deployment deployment =
                Deployment.start(ConsumerPlace.OTHER_PROCESS, settings -> settings.ringCapacity(capacity))) {
            RunningConsumer consumer = deployment.consumer();
            SimulatedApplication application =
                    SimulatedApplication.start(deployment.registry(), distribution, rate);
            TimeUnit.SECONDS.sleep(WARM_UP_SECONDS);
            consumer.scrape();
            long lostAtStart = consumer.unrecordedSamples();
            long sentAtStart = application.sentSamples();
            long cpuBefore = consumer.cpuNanos();
            for (int scrape = 0; scrape < SCRAPES; scrape++) {
                TimeUnit.MILLISECONDS.sleep(TimeUnit.SECONDS.toMillis(seconds) / SCRAPES);
                consumer.scrape();
            }
            long cpu = consumer.cpuNanos() - cpuBefore;
            long lost = consumer.unrecordedSamples() - lostAtStart;
            long sent = application.sentSamples() - sentAtStart;
            double sharedMebibytes = deployment.sharedMemoryBytes() / MEBIBYTE;
            application.stop();
            return String.format(Locale.ROOT, "%s,%d,%d,%.1f,%d,%d,%d,%.3f,%.0f",
                    distribution, rate, capacity, sharedMebibytes, sent / seconds, lostAtStart, lost,
                    100.0 * lost / sent, (double) cpu / TimeUnit.MILLISECONDS.toNanos(1) / seconds);
        }
    }
}
