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
package org.lolaf.micrometros.core.catalog;

import java.time.Duration;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.memory.PayloadReader;
import org.lolaf.micrometros.core.memory.PayloadWriter;

/**
 * The payload of a "meter added" event.
 */
@UtilityClass
class MeterDefinitionCodec {

    static void write(MeterDefinition definition, PayloadWriter payload) {
        payload.putInt(definition.type().code());
        payload.putString(definition.name());
        payload.putString(definition.description());
        payload.putString(definition.baseUnit());
        payload.putStringMap(definition.tags());
        if (definition.type() == MeterType.COUNTER) {
            payload.putInt(definition.counterRowIndex());
            return;
        }
        if (definition.type().polled()) {
            payload.putInt(definition.polledRowIndex());
            return;
        }
        write(distributionOf(definition), payload);
        payload.putDouble(definition.scale());
        payload.putOptional(definition.snapshotRowIndex(), payload::putInt);
    }

    static MeterDefinition read(PayloadReader payload) {
        MeterType type = MeterType.ofCode(payload.getInt());
        MeterDefinition.MeterDefinitionBuilder definition = MeterDefinition.builder()
                .type(type)
                .name(payload.getString())
                .description(payload.getString())
                .baseUnit(payload.getString())
                .tags(payload.getStringMap());
        if (type == MeterType.COUNTER) {
            return definition.counterRowIndex(payload.getInt()).build();
        }
        if (type.polled()) {
            return definition.polledRowIndex(payload.getInt()).build();
        }
        return definition.distribution(readDistribution(payload))
                .scale(payload.getDouble())
                .snapshotRowIndex(payload.getOptional(payload::getInt))
                .build();
    }

    private static DistributionDefinition distributionOf(MeterDefinition definition) {
        if (definition.distribution() == null) {
            throw new IllegalArgumentException(
                    "A " + definition.type() + " needs a distribution: " + definition.name());
        }
        return definition.distribution();
    }

    private static void write(DistributionDefinition distribution, PayloadWriter payload) {
        payload.putDoubles(distribution.percentiles());
        payload.putOptional(distribution.percentilePrecision(), payload::putInt);
        payload.putOptional(distribution.percentileHistogram(), payload::putBoolean);
        payload.putDoubles(distribution.serviceLevelObjectives());
        payload.putOptional(distribution.minimumExpectedValue(), payload::putDouble);
        payload.putOptional(distribution.maximumExpectedValue(), payload::putDouble);
        payload.putOptional(distribution.expiry(), expiry -> payload.putLong(expiry.toNanos()));
        payload.putOptional(distribution.bufferLength(), payload::putInt);
    }

    private static DistributionDefinition readDistribution(PayloadReader payload) {
        return DistributionDefinition.builder()
                .percentiles(payload.getDoubles())
                .percentilePrecision(payload.getOptional(payload::getInt))
                .percentileHistogram(payload.getOptional(payload::getBoolean))
                .serviceLevelObjectives(payload.getDoubles())
                .minimumExpectedValue(payload.getOptional(payload::getDouble))
                .maximumExpectedValue(payload.getOptional(payload::getDouble))
                .expiry(payload.getOptional(() -> Duration.ofNanos(payload.getLong())))
                .bufferLength(payload.getOptional(payload::getInt))
                .build();
    }
}