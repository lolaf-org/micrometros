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

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;

import org.lolaf.micrometros.core.session.ProducerIdentity;

/**
 * Builds the registry one producer's meters are recorded into: one per session, so that two producers never share
 * a meter. Called on the reader thread, so it must not wait for anything; the consumer closes the registry on a
 * thread of its own once the producer, or the consumer itself, stops.
 */
@FunctionalInterface
public interface RegistryFactory {

    /**
     * @param sampleClock the clock the registry must be built with: it follows the samples' times, so that the
     *                    windows of the maximum and of the percentiles hold the samples recorded in them
     */
    MeterRegistry create(ProducerIdentity identity, Clock sampleClock);
}
