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
package org.lolaf.micrometros.core.session;

import java.nio.file.Path;
import java.time.Duration;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

import org.lolaf.micrometros.core.ring.FullRingPolicy;

/**
 * What a producer decides for its session before it creates it.
 */
@Value
@Builder
public class SessionSettings {

    /**
     * The directory given to both sides. The session is one of its sub-directories.
     */
    @NonNull
    Path rootDirectory;
    @NonNull
    ProducerIdentity identity;
    /**
     * Every ring, the shared one included.
     */
    int ringCount;
    int ringCapacity;
    @NonNull
    FullRingPolicy fullRingPolicy;
    /**
     * The bytes of each catalog file, and so the longest definition a meter can have.
     */
    int catalogSegmentSize;
    int counterRowsPerSegment;
    /**
     * How often the consumer writes the snapshots of the timers and distribution summaries, zero for never.
     */
    @NonNull
    Duration snapshotInterval;
}
