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
package org.lolaf.micrometros.benchmarks.record;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Timer;

import org.lolaf.micrometros.benchmarks.consumer.ConsumerPlace;
import org.lolaf.micrometros.benchmarks.consumer.Deployment;
import org.lolaf.micrometros.benchmarks.meter.Distribution;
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

/**
 * The cost of recording on micrometros. The distribution is built by the consumer: it is a parameter to measure
 * what it costs an application sharing the machine with it. Fewer rings than threads measure the shared ring.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(2)
public class MicrometrosRecordBenchmark {

    @Param({"NONE", "HISTOGRAM", "PERCENTILES"})
    Distribution distribution;

    @Param({"NONE", "SAME_JVM", "OTHER_PROCESS"})
    ConsumerPlace consumer;

    @Param("64")
    int rings;

    @Param({"true", "false"})
    boolean cachedClock;

    private Deployment deployment;

    private Timer timer;

    private DistributionSummary summary;

    private Counter counter;

    private long unrecordedWhenClosed;

    @Setup
    public void setUp() throws IOException {
        deployment = Deployment.start(consumer, settings -> settings.rings(rings).cachedClock(cachedClock));
        BenchmarkMeters meters = BenchmarkMeters.register(deployment.registry(), distribution);
        timer = meters.timer();
        summary = meters.summary();
        counter = meters.counter();
    }

    @TearDown
    public synchronized void tearDown() throws IOException {
        unrecordedWhenClosed = deployment.consumer().unrecordedSamples();
        deployment.close();
        deployment = null;
    }

    /**
     * JMH may have one thread close the deployment while another still ends its last iteration.
     */
    synchronized long unrecordedSamples() {
        return deployment == null ? unrecordedWhenClosed : deployment.consumer().unrecordedSamples();
    }

    @Benchmark
    public void timer(SentSamples samples) {
        timer.record(samples.next(), TimeUnit.NANOSECONDS);
    }

    @Benchmark
    public void summary(SentSamples samples) {
        summary.record(samples.next());
    }

    @Benchmark
    public void counter() {
        counter.increment();
    }
}
