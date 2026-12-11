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

/**
 * The writing side of a ring: a circular buffer of samples of fixed capacity, written by one thread at a time.
 */
public interface Ring {

    /**
     * Never waits and never fails: what becomes of a sample when the ring is full is the full-ring policy.
     *
     * @param sampleTime milliseconds since the session started, which wrap when they pass 32 bits
     * @param value      nanoseconds for a timer, the bits of a double for a distribution summary
     */
    void write(int meterIndex, int sampleTime, long value);

    /**
     * For a writer that must not lose a sample, and waits for room before it writes. Always true under the
     * overwrite policy; under the drop policy, false while the next write would be dropped.
     */
    boolean hasRoom();
}
