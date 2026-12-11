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

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Buffers of plain memory outside the heap, for rings between threads of one process: no file is written, and no
 * other process can open them. A missing or taken name fails as it does for a file.
 */
public final class DirectMemoryProvider implements MemoryProvider {

    private final Map<String, ByteBuffer> buffers;

    public DirectMemoryProvider() {
        this.buffers = new ConcurrentHashMap<>();
    }

    /**
     * Starts on a cache line, as a mapped file starts on a page, so that the layouts' cache lines are real ones.
     */
    @Override
    public ByteBuffer create(String name, int size) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(size + 2 * NativeMemory.CACHE_LINE)
                .alignedSlice(NativeMemory.CACHE_LINE)
                .limit(size)
                .slice();
        if (buffers.putIfAbsent(name, buffer) != null) {
            throw new UncheckedIOException(new FileAlreadyExistsException(name));
        }
        return open(name);
    }

    @Override
    public ByteBuffer open(String name) {
        ByteBuffer buffer = buffers.get(name);
        if (buffer == null) {
            throw new UncheckedIOException(new NoSuchFileException(name));
        }
        return buffer.duplicate().order(ByteOrder.nativeOrder());
    }
}
