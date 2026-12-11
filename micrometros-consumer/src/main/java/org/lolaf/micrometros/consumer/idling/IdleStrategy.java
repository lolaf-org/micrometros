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
package org.lolaf.micrometros.consumer.idling;

/**
 * How a thread waits when it finds nothing to do: what trades the consumer's processor time against the samples
 * that pile up in the rings meanwhile. An instance serves one thread.
 */
@FunctionalInterface
public interface IdleStrategy {

    /**
     * @param workCount what the thread just processed; it waits if that is zero
     */
    void idle(int workCount);
}
