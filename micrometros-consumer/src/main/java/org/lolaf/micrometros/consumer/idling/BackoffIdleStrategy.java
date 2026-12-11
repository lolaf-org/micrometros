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
 * Waits more the longer there is nothing to do: it spins, then yields, then parks for a period that doubles up to a
 * ceiling. Any work brings it back to spinning, so under steady traffic it takes far more processor time than
 * {@link FixedIdleStrategy}, for samples read sooner.
 */
public final class BackoffIdleStrategy implements IdleStrategy {

    private static final int DEFAULT_MAX_SPINS = 10;
    private static final int DEFAULT_MAX_YIELDS = 5;

    /**
     * Linux's usual timer slack, which would lengthen a shorter park.
     */
    private static final Duration DEFAULT_MIN_PARK = Duration.ofNanos(50_000);
    private static final Duration DEFAULT_MAX_PARK = Duration.ofMillis(1);

    private final int maxSpins;
    private final int maxYields;
    private final long minParkNanos;
    private final long maxParkNanos;
    private int spins;
    private int yields;
    private long parkNanos;

    public BackoffIdleStrategy() {
        this(DEFAULT_MAX_SPINS, DEFAULT_MAX_YIELDS, DEFAULT_MIN_PARK, DEFAULT_MAX_PARK);
    }

    /**
     * @param maxSpins  the waits spent spinning before yielding
     * @param maxYields the waits spent yielding before parking
     * @throws IllegalArgumentException if the shortest park is not positive, or longer than the longest
     */
    public BackoffIdleStrategy(int maxSpins, int maxYields, Duration minPark, Duration maxPark) {
        if (minPark.isNegative() || minPark.isZero() || minPark.compareTo(maxPark) > 0) {
            throw new IllegalArgumentException(
                    "The parks must be positive and the shortest first, not " + minPark + " and " + maxPark);
        }
        this.maxSpins = maxSpins;
        this.maxYields = maxYields;
        this.minParkNanos = minPark.toNanos();
        this.maxParkNanos = maxPark.toNanos();
        this.spins = 0;
        this.yields = 0;
        this.parkNanos = minParkNanos;
    }

    @Override
    public void idle(int workCount) {
        if (workCount > 0) {
            reset();
        } else if (spins < maxSpins) {
            spins++;
            Thread.onSpinWait();
        } else if (yields < maxYields) {
            yields++;
            Thread.yield();
        } else {
            LockSupport.parkNanos(parkNanos);
            parkNanos = Math.min(2 * parkNanos, maxParkNanos);
        }
    }

    private void reset() {
        spins = 0;
        yields = 0;
        parkNanos = minParkNanos;
    }
}
