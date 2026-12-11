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
package org.lolaf.micrometros.consumer.threading;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * The time a thread has spent on something, which the consumer reports as a counter of seconds.
 */
public final class TimeCounter {

    private final AtomicLong nanos;

    public TimeCounter(MeterRegistry healthRegistry, String name, String description, String... tags) {
        this.nanos = new AtomicLong();
        FunctionCounter.builder(name, nanos, TimeCounter::seconds)
                .description(description)
                .baseUnit("seconds")
                .tags(tags)
                .register(healthRegistry);
    }

    /**
     * For one thread only.
     */
    public void add(long spentNanos) {
        nanos.setRelease(nanos.get() + spentNanos);
    }

    public long nanos() {
        return nanos.get();
    }

    private static double seconds(AtomicLong nanos) {
        return (double) nanos.get() / TimeUnit.SECONDS.toNanos(1);
    }
}
