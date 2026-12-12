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

import static java.nio.channels.FileChannel.MapMode.READ_WRITE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

import lombok.RequiredArgsConstructor;

/**
 * Buffers that are files of one directory mapped in memory, which is what lets another process open them.
 */
@RequiredArgsConstructor
public final class MappedFileMemoryProvider implements MemoryProvider {

    private static final int ZEROS_LENGTH = 64 * 1024;
    private static final int SMALLEST_PAGE = 4096;

    private final Path directory;

    @Override
    public ByteBuffer create(String name, int size) {
        Path file = directory.resolve(name);
        try {
            return Uninterrupted.call(() -> create(file, size));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create " + file, e);
        }
    }

    @Override
    public ByteBuffer open(String name) {
        Path file = directory.resolve(name);
        try {
            return Uninterrupted.call(() -> open(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot open " + file, e);
        }
    }

    private static ByteBuffer create(Path file, int size) throws IOException {
        try (FileChannel channel = FileChannel.open(file, CREATE_NEW, READ, WRITE)) {
            return reserveAndMap(channel, file, size);
        }
    }

    private static ByteBuffer open(Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, READ, WRITE)) {
            return channel.map(READ_WRITE, 0, channel.size()).load().order(ByteOrder.nativeOrder());
        }
    }

    private static ByteBuffer reserveAndMap(FileChannel channel, Path file, int size) throws IOException {
        try {
            writeZeros(channel, size);
            MappedByteBuffer buffer = channel.map(READ_WRITE, 0, size);
            touchEveryPage(buffer);
            return buffer.order(ByteOrder.nativeOrder());
        } catch (IOException e) {
            Files.deleteIfExists(file);
            throw e;
        }
    }

    /**
     * Written through the channel, never through the mapping: a full file system then fails here with an exception,
     * where a write to a mapped page that cannot be allocated kills the JVM.
     */
    private static void writeZeros(FileChannel channel, int size) throws IOException {
        ByteBuffer zeros = ByteBuffer.allocate(Math.min(size, ZEROS_LENGTH));
        int written = 0;
        while (written < size) {
            zeros.clear().limit(Math.min(zeros.capacity(), size - written));
            written += channel.write(zeros);
        }
    }

    private static void touchEveryPage(MappedByteBuffer buffer) {
        for (int offset = 0; offset < buffer.capacity(); offset += SMALLEST_PAGE) {
            buffer.put(offset, (byte) 0);
        }
    }
}
