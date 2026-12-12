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

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;

import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.core.session.SessionFile;

/**
 * What the consumer reports of a session in the health registry.
 */
final class SessionHealth {

    private final MeterRegistry healthRegistry;
    private final Tags tags;
    private final List<Meter> meters;

    /**
     * @param directory names the session, as two can have the same application, instance and process id: in containers,
     *                  where the process id is always the same
     * @param clock     what the lag of the sample clock is measured from
     */
    SessionHealth(
            MeterRegistry healthRegistry,
            Path directory,
            SessionFile file,
            SessionDrain drain,
            SampleClock sampleClock,
            Clock clock) {
        ProducerIdentity identity = file.identity();
        this.healthRegistry = healthRegistry;
        this.tags = Tags.of(
                "application", identity.applicationName(),
                "instance", identity.instanceName(),
                "pid", Long.toString(file.pid()),
                "session", directory.getFileName().toString());
        this.meters = List.of(
                sampleCounter(drain, "lost", "Samples overwritten in a full ring before the consumer read them",
                        SessionDrain::lostSamples),
                sampleCounter(drain, "dropped",
                        "Samples the producer did not write because its ring was full, or the shared ring busy",
                        SessionDrain::droppedSamples),
                sampleCounter(drain, "expired", "Samples read too late to be recorded", SessionDrain::expiredSamples),
                lag(sampleClock, clock));
    }

    void remove() {
        meters.forEach(healthRegistry::remove);
    }

    private Meter sampleCounter(
            SessionDrain drain, String outcome, String description, ToDoubleFunction<SessionDrain> count) {
        return FunctionCounter.builder("micrometros.consumer.samples." + outcome, drain, count)
                .description(description)
                .tags(tags)
                .register(healthRegistry);
    }

    private Meter lag(SampleClock sampleClock, Clock clock) {
        return Gauge.builder("micrometros.consumer.lag", sampleClock, samples -> secondsBetween(samples, clock))
                .description("How far the samples recorded are behind the consumer's clock")
                .baseUnit("seconds")
                .tags(tags)
                .register(healthRegistry);
    }

    private static double secondsBetween(Clock late, Clock clock) {
        return (double) (clock.wallTime() - late.wallTime()) / TimeUnit.SECONDS.toMillis(1);
    }
}
