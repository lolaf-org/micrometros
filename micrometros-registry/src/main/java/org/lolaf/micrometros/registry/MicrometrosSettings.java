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
package org.lolaf.micrometros.registry;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.session.HostName;
import org.lolaf.micrometros.core.session.RootDirectory;

/**
 * How a {@link MicrometrosMeterRegistry} records. Only the application name has no default.
 */
@Value
@Builder
public class MicrometrosSettings {

    /**
     * Names the application in what the consumer exports. Required, and not blank.
     */
    @NonNull
    String applicationName;

    /**
     * Tells apart two instances of the application. The host name by default.
     */
    @NonNull
    @Builder.Default
    String instanceName = HostName.local();

    /**
     * Free descriptions of the application, such as its version or its environment, for the consumer to export
     * with its metrics. One whose value is null is left out.
     */
    @Singular
    Map<String, String> attributes;

    /**
     * The directory the consumer watches: the same for every application it serves, and for itself, or what the
     * application records is never read. By default {@code /dev/shm/micrometros}, in memory so that nothing is
     * written to a disk, or {@code micrometros} in the temporary directory where there is no {@code /dev/shm}.
     */
    @NonNull
    @Builder.Default
    Path rootDirectory = RootDirectory.byDefault();

    /**
     * How many threads can record at once without sharing: each takes a ring at its first sample and keeps it for
     * life. The threads beyond that all record through one more ring, which they share, and which is slower. 64 by
     * default, and at least 1.
     */
    @Builder.Default
    int rings = 64;

    /**
     * The samples a ring holds, a power of two from 4: what one thread records at its peak rate between two passes
     * of the consumer. 4096 by default.
     */
    @Builder.Default
    int ringCapacity = 4096;

    /**
     * What becomes of a sample when the consumer has not kept up. Recording never waits either way. By default the
     * oldest sample is overwritten.
     */
    @NonNull
    @Builder.Default
    FullRingPolicy fullRingPolicy = FullRingPolicy.OVERWRITE_OLDEST;

    /**
     * Whether a thread of the registry reads the time for the samples. Otherwise each sample reads the system clock,
     * which is most of what recording it then costs. Off by default. Measured durations are exact either way.
     */
    @Builder.Default
    boolean cachedClock = false;

    /**
     * How often the cached clock reads the time, so how late the time of a sample can be. 10 ms by default, and
     * positive.
     */
    @NonNull
    @Builder.Default
    Duration cachedClockPrecision = Duration.ofMillis(10);

    /**
     * How often a thread of the registry reads the gauges, the function meters and the long task timers, so how old
     * their values can be when the consumer exports them. One second by default, and positive: keep it well below the
     * time between two exports, or the rates computed from a function counter are distorted.
     */
    @NonNull
    @Builder.Default
    Duration pollingInterval = Duration.ofSeconds(1);

    /**
     * How often the consumer writes back the count, the total, the maximum and the percentiles of each timer and
     * distribution summary, so how old they can be when the application reads them. 10 seconds by default, and zero
     * for never: they then read as zero. A shorter interval costs the consumer processor time, not the application.
     */
    @NonNull
    @Builder.Default
    Duration snapshotInterval = Duration.ofSeconds(10);
}
