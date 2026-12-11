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
import java.util.Map;
import java.util.function.Consumer;

/**
 * Builds the variable part of a catalog event or of the session file apart from the shared memory, so that its
 * length is known before anything is written there. Reused from one payload to the next. Any value but a number
 * may be absent: what the application left unset must reach the consumer unset.
 */
public final class PayloadWriter {

    static final int ABSENT = -1;
    private static final int PRESENT = 1;
    private static final int INITIAL_CAPACITY = 1024;

    private ByteBuffer buffer;

    public PayloadWriter() {
        this.buffer = allocate(INITIAL_CAPACITY);
    }

    public void reset() {
        buffer.clear();
    }

    public int length() {
        return buffer.position();
    }

    public void putInt(int value) {
        room(Integer.BYTES).putInt(value);
    }

    public void putLong(long value) {
        room(Long.BYTES).putLong(value);
    }

    public void putDouble(double value) {
        room(Double.BYTES).putDouble(value);
    }

    public void putBoolean(boolean value) {
        putInt(value ? 1 : 0);
    }

    /**
     * @param value  null if it is absent
     * @param putter the method of this writer that writes the value
     */
    public <T> void putOptional(T value, Consumer<T> putter) {
        if (value == null) {
            putInt(ABSENT);
            return;
        }
        putInt(PRESENT);
        putter.accept(value);
    }

    public void putDoubles(double[] values) {
        if (values == null) {
            putInt(ABSENT);
            return;
        }
        putInt(values.length);
        for (double value : values) {
            putDouble(value);
        }
    }

    public void putString(String value) {
        if (value == null) {
            putInt(ABSENT);
            return;
        }
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        putInt(utf8.length);
        room(utf8.length).put(utf8);
    }

    public void putStringMap(Map<String, String> strings) {
        putInt(strings.size());
        strings.forEach((key, value) -> {
            putString(key);
            putString(value);
        });
    }

    public void copyTo(ByteBuffer target, int offset) {
        target.duplicate().position(offset).put(buffer.duplicate().flip());
    }

    private ByteBuffer room(int bytes) {
        if (buffer.remaining() < bytes) {
            ByteBuffer larger = allocate(Math.max(2 * buffer.capacity(), buffer.position() + bytes));
            larger.put(buffer.flip());
            buffer = larger;
        }
        return buffer;
    }

    private static ByteBuffer allocate(int capacity) {
        return ByteBuffer.allocate(capacity).order(ByteOrder.nativeOrder());
    }
}
