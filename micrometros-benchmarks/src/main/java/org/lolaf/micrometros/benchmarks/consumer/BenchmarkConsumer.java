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

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import org.lolaf.micrometros.consumer.ConsumerSettings;
import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * The consumer every benchmark runs, in this JVM: default settings but the number of recorders.
 */
final class BenchmarkConsumer implements RunningConsumer {

    private final TargetRegistry target;

    private final List<PrometheusMeterRegistry> targetRegistries;

    private final SimpleMeterRegistry healthRegistry;

    private final MicrometrosConsumer consumer;

    BenchmarkConsumer(Path rootDirectory, int recorders, TargetRegistry target) {
        this.target = target;
        this.targetRegistries = new CopyOnWriteArrayList<>();
        this.healthRegistry = new SimpleMeterRegistry();
        this.consumer = new MicrometrosConsumer(
                ConsumerSettings.builder().rootDirectory(rootDirectory).recorders(recorders).build(),
                this::createTargetRegistry,
                healthRegistry);
        consumer.start();
    }

    @Override
    public double healthCount(String counter) {
        return healthRegistry.find(counter).functionCounters().stream().mapToDouble(FunctionCounter::count).sum();
    }

    @Override
    public void scrape() {
        targetRegistries.forEach(PrometheusMeterRegistry::scrape);
    }

    @Override
    public void close() {
        consumer.close();
    }

    private MeterRegistry createTargetRegistry(ProducerIdentity identity, Clock sampleClock) {
        PrometheusMeterRegistry targetRegistry = target.create(sampleClock);
        targetRegistries.add(targetRegistry);
        return targetRegistry;
    }
}
