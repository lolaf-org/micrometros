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
package org.lolaf.micrometros.core.memory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Reads back, in the order written, what a {@link PayloadWriter} built.
 */
public final class PayloadReader {

    private final ByteBuffer buffer;

    public PayloadReader(ByteBuffer source, int offset, int length) {
        this.buffer = source.duplicate()
                .position(offset)
                .limit(offset + length)
                .slice()
                .order(ByteOrder.nativeOrder());
    }

    public int getInt() {
        return buffer.getInt();
    }

    public double getDouble() {
        return buffer.getDouble();
    }

    public long getLong() {
        return buffer.getLong();
    }

    public boolean getBoolean() {
        return buffer.getInt() != 0;
    }

    /**
     * @param getter the method of this reader that reads the value
     * @return null if it is absent
     */
    public <T> T getOptional(Supplier<T> getter) {
        return buffer.getInt() == PayloadWriter.ABSENT ? null : getter.get();
    }

    public double[] getDoubles() {
        int count = buffer.getInt();
        if (count == PayloadWriter.ABSENT) {
            return null;
        }
        double[] values = new double[count];
        for (int index = 0; index < values.length; index++) {
            values[index] = buffer.getDouble();
        }
        return values;
    }

    public String getString() {
        int length = buffer.getInt();
        if (length == PayloadWriter.ABSENT) {
            return null;
        }
        byte[] utf8 = new byte[length];
        buffer.get(utf8);
        return new String(utf8, StandardCharsets.UTF_8);
    }

    public Map<String, String> getStringMap() {
        int size = buffer.getInt();
        Map<String, String> strings = new LinkedHashMap<>();
        for (int entry = 0; entry < size; entry++) {
            strings.put(getString(), getString());
        }
        return strings;
    }
}
