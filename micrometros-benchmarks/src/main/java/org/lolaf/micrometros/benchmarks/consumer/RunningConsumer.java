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

/**
 * A consumer started for a benchmark, wherever it runs.
 */
public interface RunningConsumer extends AutoCloseable {

    /**
     * @return the value of a counter of the consumer's health registry, whatever its tags; zero without a consumer
     */
    double healthCount(String counter);

    /**
     * @return the samples lost, dropped or expired since the start; zero without a consumer
     */
    default long unrecordedSamples() {
        return (long) (healthCount("micrometros.consumer.samples.lost")
                + healthCount("micrometros.consumer.samples.dropped")
                + healthCount("micrometros.consumer.samples.expired"));
    }

    /**
     * Has the target registries produce what Prometheus would read.
     */
    void scrape();

    /**
     * @return the processor time its process used, or zero if it has none of its own
     */
    default long cpuNanos() {
        return 0;
    }

    /**
     * @return what the threads of its process have allocated, or zero if it has none of its own
     */
    default long allocatedBytes() {
        return 0;
    }

    /**
     * @return the heap its process holds because of what it consumed, or zero if it has none of its own
     */
    default long liveHeapBytes() {
        return 0;
    }

    /**
     * Returns once the consumer has stopped.
     */
    @Override
    void close();
}
