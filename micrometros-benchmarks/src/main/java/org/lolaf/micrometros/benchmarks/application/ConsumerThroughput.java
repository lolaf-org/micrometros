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
import org.lolaf.micrometros.benchmarks.consumer.TargetRegistry;
import org.lolaf.micrometros.benchmarks.meter.Distribution;

/**
 * Measures the samples a consumer in another process records as it is sent more and more, by number of recorders,
 * and appends them to a CSV file: how many it sustains, and whether its reader or its recorders saturate first.
 */
@UtilityClass
public class ConsumerThroughput {

    private static final String HEADER = "target,distribution,recorders,sent M/s,recorded M/s,lost %,reader busy %,"
            + "reader blocked %,recorders busy %,consumer cpu ms/s,consumer allocation KiB/s";

    private static final int[] RATES = {500_000, 1_000_000, 2_000_000, 4_000_000};

    /**
     * Large, so that only a consumer that cannot keep up loses samples, and not one that parks for long.
     */
    private static final int RING_CAPACITY = 1 << 16;

    private static final int WARM_UP_SECONDS = 4;

    private static final double MILLION = 1_000_000;

    private static final double KIBIBYTE = 1024;

    public static void main(String[] args) throws IOException, InterruptedException {
        TargetRegistry target = TargetRegistry.valueOf(args[0]);
        Distribution distribution = Distribution.valueOf(args[1]);
        int recorders = Integer.parseInt(args[2]);
        int seconds = Integer.parseInt(args[3]);
        CsvFile file = new CsvFile(args[4], HEADER);
        for (int rate : RATES) {
            file.append(measure(target, distribution, recorders, rate, seconds));
        }
    }

    private static String measure(
            TargetRegistry target, Distribution distribution, int recorders, int rate, int seconds)
            throws IOException, InterruptedException {
        try (Deployment deployment = Deployment.start(
                ConsumerPlace.OTHER_PROCESS, recorders, target, settings -> settings.ringCapacity(RING_CAPACITY))) {
            RunningConsumer consumer = deployment.consumer();
            SimulatedApplication application =
                    SimulatedApplication.start(deployment.registry(), distribution, rate);
            TimeUnit.SECONDS.sleep(WARM_UP_SECONDS);
            Measures before = new Measures(application, consumer);
            TimeUnit.SECONDS.sleep(seconds);
            Measures after = new Measures(application, consumer);
            application.stop();
            double elapsed = (after.nanos - before.nanos) / (double) TimeUnit.SECONDS.toNanos(1);
            double sent = after.sent - before.sent;
            double lost = after.lost - before.lost;
            return String.format(Locale.ROOT, "%s,%s,%d,%.2f,%.2f,%.2f,%.0f,%.0f,%.0f,%.0f,%.0f",
                    target, distribution, recorders, sent / elapsed / MILLION, (sent - lost) / elapsed / MILLION,
                    100 * lost / sent,
                    100 * (after.readerBusy - before.readerBusy) / elapsed,
                    100 * (after.readerBlocked - before.readerBlocked) / elapsed,
                    100 * (after.recordersBusy - before.recordersBusy) / elapsed / recorders,
                    (after.cpuNanos - before.cpuNanos) / elapsed / TimeUnit.MILLISECONDS.toNanos(1),
                    (after.allocatedBytes - before.allocatedBytes) / elapsed / KIBIBYTE);
        }
    }

    private static final class Measures {

        private final long nanos;

        private final long sent;

        private final long lost;

        private final double readerBusy;

        private final double readerBlocked;

        private final double recordersBusy;

        private final long cpuNanos;

        private final long allocatedBytes;

        private Measures(SimulatedApplication application, RunningConsumer consumer) {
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
