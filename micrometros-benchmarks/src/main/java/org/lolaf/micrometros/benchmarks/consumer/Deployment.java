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
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.session.RootDirectory;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;
import org.lolaf.micrometros.registry.MicrometrosSettings.MicrometrosSettingsBuilder;

/**
 * A producer and its consumer, alone in a root directory deleted with them.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Deployment implements AutoCloseable {

    @Getter
    private final Path rootDirectory;

    @Getter
    private final MicrometrosMeterRegistry registry;

    @Getter
    private final RunningConsumer consumer;

    public static Deployment start(ConsumerPlace consumerPlace, UnaryOperator<MicrometrosSettingsBuilder> customization)
            throws IOException {
        return start(consumerPlace, 1, TargetRegistry.PROMETHEUS, customization);
    }

    public static Deployment start(
            ConsumerPlace consumerPlace,
            int recorders,
            TargetRegistry target,
            UnaryOperator<MicrometrosSettingsBuilder> customization)
            throws IOException {
        Path rootDirectory = Files.createTempDirectory(RootDirectory.byDefault().getParent(), "micrometros-benchmark-");
        RunningConsumer consumer = consumerPlace.start(rootDirectory, recorders, target);
        MicrometrosMeterRegistry registry = new MicrometrosMeterRegistry(customization
                .apply(MicrometrosSettings.builder().applicationName("benchmark").rootDirectory(rootDirectory))
                .build());
        return new Deployment(rootDirectory, registry, consumer);
    }

    public long sharedMemoryBytes() throws IOException {
        try (Stream<Path> files = Files.walk(rootDirectory)) {
            return files.filter(Files::isRegularFile).mapToLong(Deployment::size).sum();
        }
    }

    @Override
    public void close() throws IOException {
        consumer.close();
        registry.close();
        try (Stream<Path> files = Files.walk(rootDirectory)) {
            List<Path> deepestFirst = files.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            for (Path file : deepestFirst) {
                Files.delete(file);
            }
        }
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
