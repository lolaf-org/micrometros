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

import io.micrometer.core.instrument.MeterRegistry;

/**
 * The registry of a measured application, scraped as Prometheus would.
 */
interface ApplicationMetrics extends AutoCloseable {

    MeterRegistry registry();

    void scrape();

    /**
     * @return the memory shared with the consumer, which the application pays for outside its heap
     */
    default long sharedMemoryBytes() throws IOException {
        return 0;
    }

    default long consumerCpuNanos() {
        return 0;
    }

    default long consumerHeapBytes() {
        return 0;
    }

    default long unrecordedSamples() {
        return 0;
    }

    @Override
    void close() throws IOException;
}
