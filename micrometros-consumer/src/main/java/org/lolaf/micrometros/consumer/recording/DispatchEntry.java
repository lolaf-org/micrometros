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
package org.lolaf.micrometros.consumer.recording;

import lombok.experimental.UtilityClass;

/**
 * What a dispatch entry is, told by its meter field: a sample when it is a meter index, never negative, and
 * otherwise one of these. Samples and meter events are those of the session last selected.
 */
@UtilityClass
class DispatchEntry {

    /**
     * The session is in the recorder's queue.
     */
    static final int SESSION_ADDED = -1;

    /**
     * The time field holds the session's number, here and for a session retired.
     */
    static final int SESSION_SELECTED = -2;

    static final int SESSION_RETIRED = -3;

    /**
     * The time field holds the meter's index, here and for a meter removed. Its definition is in the recorder's
     * queue.
     */
    static final int METER_ADDED = -4;

    static final int METER_REMOVED = -5;

    /**
     * The value is the time of the pass.
     */
    static final int PASS_ENDED = -6;
}
