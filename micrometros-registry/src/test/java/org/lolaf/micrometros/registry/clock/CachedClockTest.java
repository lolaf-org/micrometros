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
package org.lolaf.micrometros.registry.clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;
import org.junit.jupiter.api.Test;

class CachedClockTest {

    private static final Duration NEVER_AGAIN = Duration.ofHours(1);

    @Test
    void its_wall_time_follows_the_system_clock() {
        try (CachedClock clock = new CachedClock(Duration.ofMillis(10))) {
            long start = clock.wallTime();

            assertThat(start).isCloseTo(System.currentTimeMillis(), within(1_000L));
            await().until(() -> clock.wallTime() >= start + 100);
        }
    }

    @Test
    void its_wall_time_stands_still_between_two_reads_while_its_monotonic_time_goes_on() throws InterruptedException {
        try (CachedClock clock = new CachedClock(NEVER_AGAIN)) {
            TimeUnit.MILLISECONDS.sleep(50);
            long wallTime = clock.wallTime();
            long monotonicTime = clock.monotonicTime();

            TimeUnit.MILLISECONDS.sleep(20);

            assertThat(clock.wallTime()).isEqualTo(wallTime).isLessThan(Clock.SYSTEM.wallTime());
            assertThat(clock.monotonicTime() - monotonicTime)
                    .isGreaterThanOrEqualTo(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    @Test
    void its_wall_time_stops_once_closed() throws InterruptedException {
        CachedClock clock = new CachedClock(Duration.ofMillis(1));
        clock.close();
        TimeUnit.MILLISECONDS.sleep(50);
        long wallTime = clock.wallTime();

        TimeUnit.MILLISECONDS.sleep(50);

        assertThat(clock.wallTime()).isEqualTo(wallTime);
    }
}
