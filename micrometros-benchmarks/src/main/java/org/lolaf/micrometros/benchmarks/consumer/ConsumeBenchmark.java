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

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

import org.lolaf.micrometros.benchmarks.meter.Distribution;
import org.lolaf.micrometros.benchmarks.record.Samples;
import org.lolaf.micrometros.consumer.recording.DirectRecording;
import org.lolaf.micrometros.consumer.session.ConsumedSession;
import org.lolaf.micrometros.consumer.session.SessionDiscovery;
import org.lolaf.micrometros.consumer.snapshot.SnapshotScheduler;

/**
 * What the consumer's reader thread costs, without dispatch: to consume a sample, and to look at rings that hold
 * none. The samples were just written by the same thread, so they are in its cache, unlike those of another process.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(2)
public class ConsumeBenchmark {

    private static final int SAMPLES_PER_PASS = 1024;

    private static final Duration MAX_SAMPLE_AGE = Duration.ofMinutes(1);

    @Param({"NOOP", "PROMETHEUS"})
    TargetRegistry target;

    @Param({"NONE", "HISTOGRAM", "PERCENTILES"})
    Distribution distribution;

    @Param({"1", "1000"})
    int timerCount;

    private BenchmarkProducer producer;

    private List<Timer> timers;

    private DirectRecording recording;

    private ConsumedSession session;

    @Setup
    public void setUp() throws IOException {
        producer = BenchmarkProducer.start(settings -> settings.snapshotInterval(Duration.ZERO));
        timers = new ArrayList<>();
        for (int number = 0; number < timerCount; number++) {
            Timer.Builder timer = Timer.builder("timer").tag("number", Integer.toString(number));
            distribution.applyTo(timer);
            timers.add(timer.register(producer.registry()));
        }
        recording = new DirectRecording();
        session = new SessionDiscovery(
                producer.rootDirectory(),
                MAX_SAMPLE_AGE,
                (identity, sampleClock) -> target.create(sampleClock),
                new SimpleMeterRegistry(),
                recording,
                new SnapshotScheduler(),
                Clock.SYSTEM).takeUpNewSessions().get(0);
        recording.sessionTakenUp(session.target());
    }

    @TearDown
    public void tearDown() throws IOException {
        session.close();
        producer.close();
    }

    @Benchmark
    @OperationsPerInvocation(SAMPLES_PER_PASS)
    public int sample(WrittenSamples written) {
        return drainPass();
    }

    @Benchmark
    public int emptyPass() {
        return drainPass();
    }

    private int drainPass() {
        long now = Clock.SYSTEM.wallTime();
        int read = session.drainPass(now, false);
        recording.passEnded(now);
        return read;
    }

    @State(Scope.Thread)
    public static class WrittenSamples {

        private final Samples samples;

        public WrittenSamples() {
            this.samples = new Samples();
        }

        /**
         * At each invocation, which is long enough for the time JMH takes to start and stop its clock not to count.
         */
        @Setup(Level.Invocation)
        public void write(ConsumeBenchmark benchmark) {
            for (int sample = 0; sample < SAMPLES_PER_PASS; sample++) {
                benchmark.timers.get(sample % benchmark.timerCount).record(samples.next(), TimeUnit.NANOSECONDS);
            }
        }
    }
}
