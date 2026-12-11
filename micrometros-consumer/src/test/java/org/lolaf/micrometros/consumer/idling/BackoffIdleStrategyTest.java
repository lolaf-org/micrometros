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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.lolaf.micrometros.consumer.idling.FixedIdleStrategyTest.timeToIdle;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class BackoffIdleStrategyTest {

    private static final Duration LONG_PARK = Duration.ofSeconds(10);

    private static final Duration NO_PARK = Duration.ofSeconds(5);

    @Test
    void it_spins_and_yields_before_it_parks() {
        IdleStrategy strategy =
                new BackoffIdleStrategy(1, 1, Duration.ofMillis(50), Duration.ofMillis(50));
        IdleStrategy neverParkingInTime = new BackoffIdleStrategy(1, 1, LONG_PARK, LONG_PARK);

        assertThat(timeToIdle(neverParkingInTime, 0)).isLessThan(NO_PARK);
        assertThat(timeToIdle(neverParkingInTime, 0)).isLessThan(NO_PARK);

        strategy.idle(0);
        strategy.idle(0);
        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(40));
    }

    @Test
    void its_parks_lengthen_up_to_the_longest() {
        IdleStrategy strategy = new BackoffIdleStrategy(0, 0, Duration.ofMillis(10), Duration.ofMillis(40));

        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(8));
        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(16));
        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(32));
        for (int park = 0; park < 10; park++) {
            assertThat(timeToIdle(strategy, 0)).isBetween(Duration.ofMillis(32), NO_PARK);
        }
    }

    @Test
    void work_brings_it_back_to_spinning() {
        IdleStrategy strategy = new BackoffIdleStrategy(1, 0, LONG_PARK, LONG_PARK);

        for (int round = 0; round < 3; round++) {
            assertThat(timeToIdle(strategy, 0)).isLessThan(NO_PARK);
            assertThat(timeToIdle(strategy, 1)).isLessThan(NO_PARK);
        }
    }

    @Test
    void parks_out_of_order_or_not_positive_are_refused() {
        assertThatThrownBy(() -> new BackoffIdleStrategy(0, 0, Duration.ZERO, Duration.ofMillis(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> new BackoffIdleStrategy(0, 0, Duration.ofMillis(2), Duration.ofMillis(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("shortest first");
    }
}
