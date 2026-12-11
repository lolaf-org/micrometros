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

import java.time.Duration;

import org.junit.jupiter.api.Test;

class FixedIdleStrategyTest {

    @Test
    void it_parks_for_its_time_when_there_is_nothing_to_do() {
        IdleStrategy strategy = new FixedIdleStrategy(Duration.ofMillis(50));

        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(40));
        assertThat(timeToIdle(strategy, 0)).isGreaterThan(Duration.ofMillis(40));
    }

    @Test
    void it_does_not_park_after_work() {
        IdleStrategy strategy = new FixedIdleStrategy(Duration.ofSeconds(10));

        assertThat(timeToIdle(strategy, 3)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void a_park_that_is_not_positive_is_refused() {
        assertThatThrownBy(() -> new FixedIdleStrategy(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The park must be positive, not PT0S");
    }

    static Duration timeToIdle(IdleStrategy strategy, int workCount) {
        long start = System.nanoTime();
        strategy.idle(workCount);
        return Duration.ofNanos(System.nanoTime() - start);
    }
}
