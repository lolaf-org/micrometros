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
package org.lolaf.micrometros.registry.meter;

import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.internal.DefaultGauge;
import io.micrometer.core.instrument.util.TimeUtils;

final class MicrometrosTimeGauge<T> extends DefaultGauge<T> implements TimeGauge {

    private final TimeUnit baseTimeUnit;

    MicrometrosTimeGauge(
            Meter.Id id, T obj, TimeUnit functionUnit, ToDoubleFunction<T> function, TimeUnit baseTimeUnit) {
        super(id.withBaseUnit(baseTimeUnit.name().toLowerCase(Locale.ROOT)), obj,
                read -> TimeUtils.convert(function.applyAsDouble(read), functionUnit, baseTimeUnit));
        this.baseTimeUnit = baseTimeUnit;
    }

    @Override
    public TimeUnit baseTimeUnit() {
        return baseTimeUnit;
    }
}
