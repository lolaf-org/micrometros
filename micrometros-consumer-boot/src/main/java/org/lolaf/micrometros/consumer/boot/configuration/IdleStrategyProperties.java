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
package org.lolaf.micrometros.consumer.boot.configuration;

import java.time.Duration;

import org.lolaf.micrometros.consumer.idling.BackoffIdleStrategy;
import org.lolaf.micrometros.consumer.idling.FixedIdleStrategy;
import org.lolaf.micrometros.consumer.idling.IdleStrategy;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How the consumer waits when it finds nothing to read.
 *
 * @param type    fixed, or backoff, which reads the samples sooner for far more processor time
 * @param fixed   for the fixed strategy
 * @param backoff for the backoff strategy
 */
public record IdleStrategyProperties(
        @DefaultValue("fixed") Type type, @DefaultValue Fixed fixed, @DefaultValue Backoff backoff) {

    IdleStrategy create() {
        return switch (type) {
            case FIXED -> new FixedIdleStrategy(fixed.park);
            case BACKOFF ->
                    new BackoffIdleStrategy(backoff.maxSpins, backoff.maxYields, backoff.minPark, backoff.maxPark);
        };
    }

    /**
     * The idle strategies the consumer offers.
     */
    public enum Type {

        /**
         * A {@link FixedIdleStrategy}, the default.
         */
        FIXED,

        /**
         * A {@link BackoffIdleStrategy}.
         */
        BACKOFF
    }

    /**
     * @param park the length of each wait. The rings of the applications must hold what they record meanwhile.
     */
    public record Fixed(@DefaultValue("2ms") Duration park) {
    }

    /**
     * @param maxSpins  the waits spent spinning before yielding
     * @param maxYields the waits spent yielding before parking
     * @param minPark   the first park, which then doubles
     * @param maxPark   the longest park
     */
    public record Backoff(
            @DefaultValue("10") int maxSpins,
            @DefaultValue("5") int maxYields,
            @DefaultValue("50us") Duration minPark,
            @DefaultValue("1ms") Duration maxPark) {
    }
}
