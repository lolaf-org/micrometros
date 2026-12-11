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
package org.lolaf.micrometros.consumer.session;

import lombok.experimental.UtilityClass;

/**
 * A sample's time is 32 bits of milliseconds, which wrap every 49 days.
 */
@UtilityClass
class SampleTime {

    /**
     * @param nearbyMillis a time near the sample's, which is recent: its full time is the one nearest
     * @return the milliseconds from the session's start to the sample, as for the nearby time
     */
    static long sinceStart(int sampleTime, long nearbyMillis) {
        return nearbyMillis + (sampleTime - (int) nearbyMillis);
    }
}
