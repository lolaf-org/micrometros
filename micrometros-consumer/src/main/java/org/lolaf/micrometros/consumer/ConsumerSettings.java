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
package org.lolaf.micrometros.consumer;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

import org.lolaf.micrometros.consumer.idling.FixedIdleStrategy;
import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.lolaf.micrometros.core.session.RootDirectory;

/**
 * How a {@link MicrometrosConsumer} consumes. Every setting has a default.
 */
@Value
@Builder
public class ConsumerSettings {

    /**
     * The directory the producers create their sessions in, and the only one searched: a producer given another is
     * never found. The same default as theirs.
     */
    @NonNull
    @Builder.Default
    Path rootDirectory = RootDirectory.byDefault();

    /**
     * Beyond it a sample is discarded and counted as expired: Micrometer cannot record a value at a past time, so
     * a sample recorded late would count in the wrong window. One minute by default, and positive.
     */
    @NonNull
    @Builder.Default
    Duration maxSampleAge = Duration.ofMinutes(1);

    /**
     * How a thread of the consumer waits when it finds nothing to read, called once per thread. By default a
     * {@link FixedIdleStrategy} of 2 ms.
     */
    @NonNull
    @Builder.Default
    Supplier<IdleStrategy> idleStrategy = FixedIdleStrategy::new;

    /**
     * The threads that record into the target meters, each owning a share of them. With one, the reader thread
     * records itself; with more, it only reads and dispatches, for producers it alone cannot keep up with. 1 by
     * default, and at least 1.
     */
    @Builder.Default
    int recorders = 1;

    /**
     * The entries between the reader thread and each recorder thread, a power of two from 4. A full one makes the
     * reader wait. Unused with one recorder. 16,384 by default.
     */
    @Builder.Default
    int dispatchRingCapacity = 16_384;

    /**
     * How often the root directory is searched for new sessions. 100 ms by default, and positive.
     */
    @NonNull
    @Builder.Default
    Duration sessionDiscoveryInterval = Duration.ofMillis(100);

    /**
     * The names of the applications each exporter exports, by the exporter's name, where {@code *} stands for any
     * characters. An exporter left out exports them all. Each application must match one exporter only: the first
     * exports it, and an error is logged.
     */
    @Singular("exporterApplications")
    Map<String, List<String>> applicationsByExporter;
}
