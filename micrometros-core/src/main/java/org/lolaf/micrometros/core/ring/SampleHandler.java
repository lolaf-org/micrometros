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
 * Receives the samples a ring reader drains, as plain values so that no object is created per sample.
 */
public interface SampleHandler {

    /**
     * @param sampleTime milliseconds since the session started, on 32 bits
     * @param value      nanoseconds for a timer, the bits of a double for a distribution summary
     */
    void handle(int meterIndex, int sampleTime, long value);
}
