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
package org.lolaf.micrometros.core.memory;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * What a file of a session holds, as written in its header.
 */
@Getter
@RequiredArgsConstructor
public enum FileKind {

    RINGS(1),
    COUNTERS(2),
    SESSION(3),
    CATALOG(4),
    POLLED(5),
    SNAPSHOTS(6);

    private final int code;
}
