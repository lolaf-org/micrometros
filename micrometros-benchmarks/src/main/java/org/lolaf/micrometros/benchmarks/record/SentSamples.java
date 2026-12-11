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

import org.openjdk.jmh.annotations.AuxCounters;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.ThreadParams;

/**
 * The values a thread records, with how many an iteration sent and how many of them the consumer never recorded,
 * reported beside the time: a benchmark records far faster than an application, so most are lost. Means nothing
 * without a consumer.
 */
@State(Scope.Thread)
@AuxCounters(AuxCounters.Type.EVENTS)
public class SentSamples {

    public long sent;

    public long unrecorded;

    private final Samples samples;

    private long unrecordedBefore;

    public SentSamples() {
        this.sent = 0;
        this.unrecorded = 0;
        this.samples = new Samples();
        this.unrecordedBefore = 0;
    }

    @Setup(Level.Iteration)
    public void start(MicrometrosRecordBenchmark benchmark, ThreadParams thread) {
        if (isFirst(thread)) {
            unrecordedBefore = benchmark.unrecordedSamples();
        }
    }

    @TearDown(Level.Iteration)
    public void stop(MicrometrosRecordBenchmark benchmark, ThreadParams thread) {
        if (isFirst(thread)) {
            unrecorded = benchmark.unrecordedSamples() - unrecordedBefore;
        }
    }

    /**
     * Not public, or JMH would take it for a counter.
     */
    long next() {
        sent++;
        return samples.next();
    }

    private static boolean isFirst(ThreadParams thread) {
        return thread.getThreadIndex() == 0;
    }
}
