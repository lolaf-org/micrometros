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
package org.lolaf.micrometros.core.catalog;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * The kinds of meter a session carries, named apart from Micrometer's so that the format does not move with it.
 */
@Getter
@RequiredArgsConstructor
public enum MeterType {

    TIMER(1, false),
    DISTRIBUTION_SUMMARY(2, false),
    COUNTER(3, false),
    GAUGE(4, true),
    TIME_GAUGE(5, true),
    FUNCTION_COUNTER(6, true),
    FUNCTION_TIMER(7, true),
    LONG_TASK_TIMER(8, true);

    private final int code;

    /**
     * Whether its value is read at an interval and kept in a polled row, rather than recorded.
     */
    private final boolean polled;

    static MeterType ofCode(int code) {
        for (MeterType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new UnsupportedFormatException("Unknown meter type " + code);
    }
}
