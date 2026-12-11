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

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;

/**
 * Parks for the same time whenever there is nothing to do, so that samples gather and are read many at once. A ring
 * must hold what its thread records meanwhile.
 */
public final class FixedIdleStrategy implements IdleStrategy {

    private static final Duration DEFAULT_PARK = Duration.ofMillis(2);

    private final long parkNanos;

    public FixedIdleStrategy() {
        this(DEFAULT_PARK);
    }

    /**
     * @throws IllegalArgumentException if the park is not positive
     */
    public FixedIdleStrategy(Duration park) {
        if (park.isNegative() || park.isZero()) {
            throw new IllegalArgumentException("The park must be positive, not " + park);
        }
        this.parkNanos = park.toNanos();
    }

    @Override
    public void idle(int workCount) {
        if (workCount == 0) {
            LockSupport.parkNanos(parkNanos);
        }
    }
}
