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

import org.lolaf.micrometros.benchmarks.consumer.ConsumerPlace;
import org.lolaf.micrometros.benchmarks.consumer.Deployment;

/**
 * An application recording on micrometros, whose consumer is scraped in its stead.
 */
final class MicrometrosMetrics implements ApplicationMetrics {

    private final Deployment deployment;

    MicrometrosMetrics(ConsumerPlace consumerPlace, boolean cachedClock) throws IOException {
        this.deployment = Deployment.start(consumerPlace, settings -> settings.cachedClock(cachedClock));
    }

    @Override
    public MeterRegistry registry() {
        return deployment.registry();
    }

    @Override
    public void scrape() {
        deployment.consumer().scrape();
    }

    @Override
    public long sharedMemoryBytes() throws IOException {
        return deployment.sharedMemoryBytes();
    }

    @Override
    public long consumerCpuNanos() {
        return deployment.consumer().cpuNanos();
    }

    @Override
    public long consumerHeapBytes() {
        return deployment.consumer().liveHeapBytes();
    }

    @Override
    public long unrecordedSamples() {
        return deployment.consumer().unrecordedSamples();
    }

    @Override
    public void close() throws IOException {
        deployment.close();
    }
}
