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
package org.lolaf.micrometros.registry.polling;

import java.util.function.IntFunction;

import io.micrometer.core.instrument.Meter;

import lombok.Getter;

import org.lolaf.micrometros.core.catalog.Catalog;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.polled.PolledRows;

/**
 * A meter the poller polls. For that thread only, apart from its removal, which the application's thread does.
 */
final class PolledMeter {

    private static final int NOT_ENTERED = -1;

    @Getter
    private final Meter meter;
    private final IntFunction<MeterDefinition> definitionByRowIndex;
    private final PolledValues values;
    private PolledRow row;
    private int meterIndex;
    private boolean failed;
    private volatile boolean removed;

    PolledMeter(Meter meter, IntFunction<MeterDefinition> definitionByRowIndex, PolledValues values) {
        this.meter = meter;
        this.definitionByRowIndex = definitionByRowIndex;
        this.values = values;
        this.row = null;
        this.meterIndex = NOT_ENTERED;
        this.failed = false;
        this.removed = false;
    }

    void allocateRow(PolledRows rows) {
        if (row == null) {
            row = rows.allocate();
        }
    }

    void poll() {
        values.writeTo(row);
    }

    /**
     * Once polled: the consumer would export a zero that the meter never was. Does nothing once removed.
     */
    synchronized void enterIn(Catalog catalog) {
        if (!removed && meterIndex == NOT_ENTERED) {
            meterIndex = catalog.add(definitionByRowIndex.apply(row.index()));
        }
    }

    synchronized void removeFrom(Catalog catalog) {
        removed = true;
        if (meterIndex != NOT_ENTERED) {
            catalog.remove(meterIndex);
        }
    }

    /**
     * @return whether it is the first time
     */
    boolean markFailed() {
        boolean first = !failed;
        failed = true;
        return first;
    }

    boolean isRemoved() {
        return removed;
    }
}
