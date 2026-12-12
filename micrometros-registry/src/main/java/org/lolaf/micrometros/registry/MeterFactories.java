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
package org.lolaf.micrometros.registry;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.lolaf.micrometros.core.session.Session;
import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.core.session.SessionSettings;
import org.lolaf.micrometros.registry.clock.CachedClock;
import org.lolaf.micrometros.registry.meter.MeterFactory;
import org.lolaf.micrometros.registry.meter.NoopMeterFactory;
import org.lolaf.micrometros.registry.meter.SessionMeterFactory;
import org.lolaf.micrometros.registry.ring.SampleTimes;

/**
 * Creates the session of a registry and the factory of its meters.
 */
@Slf4j
@UtilityClass
class MeterFactories {

    private static final int CATALOG_SEGMENT_SIZE = 256 * 1024;
    private static final int COUNTER_ROWS_PER_SEGMENT = 512;

    /**
     * @param clock       gives the session its start, and the timers their durations
     * @param cachedClock whether the samples have their time from a cached clock rather than from that one
     * @return a factory of meters that record nothing if the session cannot be created
     * @throws IllegalArgumentException if a setting is out of range
     */
    static MeterFactory create(
            MicrometrosSettings settings, Clock clock, boolean cachedClock, TimeUnit baseTimeUnit) {
        SessionSettings sessionSettings = sessionSettings(settings);
        deleteDeadSessions(settings);
        try {
            Session session = Session.create(sessionSettings, clock.wallTime());
            log.info("Micrometros records into {}", session.directory());
            SampleTimes sampleTimes = new SampleTimes(
                    cachedClock ? new CachedClock(settings.cachedClockPrecision()) : clock,
                    session.file().startTimeMillis());
            return new SessionMeterFactory(
                    session, clock, sampleTimes, baseTimeUnit, settings.pollingInterval());
        } catch (UncheckedIOException e) {
            log.error("Micrometros cannot create its session in {}: its meters record nothing",
                    settings.rootDirectory(), e);
            return new NoopMeterFactory();
        }
    }

    /**
     * So that the sessions of this application that ended with no consumer to read them do not hold memory for
     * ever.
     */
    private static void deleteDeadSessions(MicrometrosSettings settings) {
        List<Path> directories;
        try {
            directories = SessionDirectories.list(settings.rootDirectory());
        } catch (UncheckedIOException e) {
            log.warn("Micrometros cannot look for dead sessions in {}", settings.rootDirectory(), e);
            return;
        }
        for (Path directory : directories) {
            deleteIfDead(directory, settings.applicationName());
        }
    }

    private static void deleteIfDead(Path directory, String applicationName) {
        try {
            if (SessionDirectories.deleteIfDead(directory, applicationName)) {
                log.info("Micrometros deleted {}: its producer is gone and no consumer read it", directory);
            }
        } catch (RuntimeException e) {
            log.warn("Micrometros cannot delete the dead session {}", directory, e);
        }
    }

    private static SessionSettings sessionSettings(MicrometrosSettings settings) {
        if (settings.applicationName().isBlank()) {
            throw new IllegalArgumentException("The application name must not be blank");
        }
        if (settings.rings() < 1) {
            throw new IllegalArgumentException("At least one ring is needed, not " + settings.rings());
        }
        requirePositive("The precision of the cached clock", settings.cachedClockPrecision());
        requirePositive("The polling interval", settings.pollingInterval());
        if (settings.snapshotInterval().isNegative()) {
            throw new IllegalArgumentException(
                    "The snapshot interval must not be negative, not " + settings.snapshotInterval());
        }
        return SessionSettings.builder()
                .rootDirectory(settings.rootDirectory())
                .identity(ProducerIdentity.builder()
                        .applicationName(settings.applicationName())
                        .instanceName(settings.instanceName())
                        .attributes(attributesWithAValue(settings))
                        .build())
                .ringCount(settings.rings() + 1)
                .ringCapacity(settings.ringCapacity())
                .fullRingPolicy(settings.fullRingPolicy())
                .catalogSegmentSize(CATALOG_SEGMENT_SIZE)
                .counterRowsPerSegment(COUNTER_ROWS_PER_SEGMENT)
                .snapshotInterval(settings.snapshotInterval())
                .build();
    }

    /**
     * One without a value is common: the version of an application started from its classes, for instance.
     */
    private static Map<String, String> attributesWithAValue(MicrometrosSettings settings) {
        Map<String, String> attributes = new LinkedHashMap<>(settings.attributes());
        attributes.entrySet().removeIf(attribute -> {
            boolean incomplete = attribute.getKey() == null || attribute.getValue() == null;
            if (incomplete) {
                log.warn("Micrometros does not export the attribute {}: it has no value", attribute.getKey());
            }
            return incomplete;
        });
        return attributes;
    }

    private static void requirePositive(String name, Duration duration) {
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException(name + " must be positive, not " + duration);
        }
    }
}
