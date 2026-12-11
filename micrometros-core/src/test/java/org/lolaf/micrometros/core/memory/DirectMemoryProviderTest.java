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

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;

import org.junit.jupiter.api.Test;

class DirectMemoryProviderTest {

    private final DirectMemoryProvider memory = new DirectMemoryProvider();

    @Test
    void a_buffer_opened_by_name_is_the_memory_created_under_it() {
        ByteBuffer created = memory.create("rings", 256);
        ByteBuffer opened = memory.open("rings");

        NativeMemory.LONGS.setRelease(created, 64, 42L);

        assertThat((long) NativeMemory.LONGS.getAcquire(opened, 64)).isEqualTo(42L);
        assertThat(opened.capacity()).isEqualTo(256);
    }

    @Test
    void a_created_buffer_is_zeros_starting_on_a_cache_line() {
        ByteBuffer created = memory.create("rings", 100);

        assertThat(created.alignmentOffset(0, NativeMemory.CACHE_LINE)).isZero();
        for (int offset = 0; offset < created.capacity(); offset++) {
            assertThat(created.get(offset)).isZero();
        }
    }

    @Test
    void a_name_is_created_once() {
        memory.create("rings", 64);

        assertThatThrownBy(() -> memory.create("rings", 64))
                .isInstanceOf(UncheckedIOException.class)
                .hasCauseInstanceOf(FileAlreadyExistsException.class);
    }

    @Test
    void a_name_never_created_cannot_be_opened() {
        assertThatThrownBy(() -> memory.open("rings"))
                .isInstanceOf(UncheckedIOException.class)
                .hasCauseInstanceOf(NoSuchFileException.class);
    }
}
