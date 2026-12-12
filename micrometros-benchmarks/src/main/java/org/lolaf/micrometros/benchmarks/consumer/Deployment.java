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
import java.util.function.UnaryOperator;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings.MicrometrosSettingsBuilder;

/**
 * A producer in this JVM, and its consumer in another process.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Deployment implements AutoCloseable {

    private final BenchmarkProducer producer;

    @Getter
    private final RemoteConsumer consumer;

    public static Deployment start(int recorders, UnaryOperator<MicrometrosSettingsBuilder> customization)
            throws IOException {
        BenchmarkProducer producer = BenchmarkProducer.start(customization);
        return new Deployment(producer, RemoteConsumer.start(producer.rootDirectory(), recorders));
    }

    public MicrometrosMeterRegistry registry() {
        return producer.registry();
    }

    public long sharedMemoryBytes() throws IOException {
        return producer.sharedMemoryBytes();
    }

    @Override
    public void close() throws IOException {
        consumer.close();
        producer.close();
    }
}
