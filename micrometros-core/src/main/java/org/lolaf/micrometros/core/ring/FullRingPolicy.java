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
package org.lolaf.micrometros.core.ring;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * What a writer does when its ring is full. It never waits under either policy.
 */
@Getter
@RequiredArgsConstructor
public enum FullRingPolicy {

    /**
     * The new sample takes the place of the oldest, and the writer never looks at the reader.
     */
    OVERWRITE_OLDEST(1),

    /**
     * The new sample is not written, and is counted as dropped.
     */
    DROP_NEWEST(2);

    private final int code;

    /**
     * @throws UnsupportedFormatException if no policy has that code
     */
    public static FullRingPolicy ofCode(int code) {
        for (FullRingPolicy policy : values()) {
            if (policy.code == code) {
                return policy;
            }
        }
        throw new UnsupportedFormatException("Unknown full-ring policy " + code);
    }
}
