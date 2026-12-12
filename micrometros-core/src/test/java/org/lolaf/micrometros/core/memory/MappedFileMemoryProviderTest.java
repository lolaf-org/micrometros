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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MappedFileMemoryProviderTest {

    private static final int SIZE = 10_000;

    @TempDir
    Path directory;

    @Test
    void a_created_buffer_has_the_size_asked_and_holds_zeros() throws IOException {
        ByteBuffer buffer = new MappedFileMemoryProvider(directory).create("rings", SIZE);

        assertThat(buffer.capacity()).isEqualTo(SIZE);
        assertThat(buffer.order()).isEqualTo(ByteOrder.nativeOrder());
        assertThat(Files.size(directory.resolve("rings"))).isEqualTo(SIZE);
        byte[] content = new byte[SIZE];
        buffer.get(content);
        assertThat(content).containsOnly(0);
    }

    @Test
    void a_buffer_larger_than_one_block_of_zeros_is_reserved_whole() throws IOException {
        int size = 200_000;

        ByteBuffer buffer = new MappedFileMemoryProvider(directory).create("rings", size);

        assertThat(buffer.capacity()).isEqualTo(size);
        assertThat(Files.size(directory.resolve("rings"))).isEqualTo(size);
    }

    @Test
    void two_providers_of_one_directory_share_the_memory() {
        ByteBuffer created = new MappedFileMemoryProvider(directory).create("rings", SIZE);
        ByteBuffer opened = new MappedFileMemoryProvider(directory).open("rings");

        created.putLong(128, 42);
        opened.putLong(SIZE - Long.BYTES, 43);

        assertThat(opened.capacity()).isEqualTo(SIZE);
        assertThat(opened.order()).isEqualTo(ByteOrder.nativeOrder());
        assertThat(opened.getLong(128)).isEqualTo(42);
        assertThat(created.getLong(SIZE - Long.BYTES)).isEqualTo(43);
    }

    @Test
    void a_name_already_taken_is_refused_and_its_memory_kept() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);
        ByteBuffer first = memory.create("rings", SIZE);
        first.putLong(0, 42);

        assertThatThrownBy(() -> memory.create("rings", SIZE))
                .isInstanceOf(UncheckedIOException.class)
                .hasCauseInstanceOf(FileAlreadyExistsException.class);
        assertThat(memory.open("rings").getLong(0)).isEqualTo(42);
    }

    @Test
    void a_name_never_created_cannot_be_opened() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        assertThatThrownBy(() -> memory.open("rings"))
                .isInstanceOf(UncheckedIOException.class)
                .hasCauseInstanceOf(NoSuchFileException.class);
    }

    @Test
    void an_interrupted_thread_creates_and_opens_a_buffer_and_stays_interrupted() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory);

        Thread.currentThread().interrupt();
        memory.create("rings", SIZE).putLong(0, 42);
        assertThat(Thread.interrupted()).isTrue();

        Thread.currentThread().interrupt();
        assertThat(memory.open("rings").getLong(0)).isEqualTo(42);
        assertThat(Thread.interrupted()).isTrue();
    }

    @Test
    void a_buffer_that_cannot_be_created_leaves_no_file() {
        MappedFileMemoryProvider memory = new MappedFileMemoryProvider(directory.resolve("missing"));

        assertThatThrownBy(() -> memory.create("rings", SIZE)).isInstanceOf(UncheckedIOException.class);
        assertThat(directory).isEmptyDirectory();
    }
}
