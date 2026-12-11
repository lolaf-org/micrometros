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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class CollectedEvents implements CatalogHandler {

    private final List<String> events;

    private final Map<Integer, MeterDefinition> definitions;

    CollectedEvents() {
        this.events = new ArrayList<>();
        this.definitions = new LinkedHashMap<>();
    }

    @Override
    public void meterAdded(int meterIndex, MeterDefinition definition) {
        events.add("added " + meterIndex + " " + definition.name());
        definitions.put(meterIndex, definition);
    }

    @Override
    public void meterRemoved(int meterIndex) {
        events.add("removed " + meterIndex);
    }

    List<String> events() {
        return events;
    }

    Map<Integer, MeterDefinition> definitions() {
        return definitions;
    }
}
