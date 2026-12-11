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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.jupiter.api.Test;

class FileHeaderTest {

    private static final int FORMAT_VERSION_OFFSET = 4;

    @Test
    void a_written_header_is_accepted_for_its_kind() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(FileHeader.SIZE);

        FileHeader.write(buffer, FileKind.RINGS);

        assertThatCode(() -> FileHeader.verify(buffer, FileKind.RINGS)).doesNotThrowAnyException();
    }

    @Test
    void a_file_of_another_kind_is_refused() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(FileHeader.SIZE);
        FileHeader.write(buffer, FileKind.COUNTERS);

        assertThatThrownBy(() -> FileHeader.verify(buffer, FileKind.RINGS))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("RINGS");
    }

    @Test
    void a_file_that_is_not_ours_is_refused() {
        assertThatThrownBy(() -> FileHeader.verify(ByteBuffer.allocateDirect(FileHeader.SIZE), FileKind.RINGS))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("Not a micrometros file");
    }

    @Test
    void a_file_too_short_for_a_header_is_refused() {
        assertThatThrownBy(() -> FileHeader.verify(ByteBuffer.allocateDirect(FileHeader.SIZE - 1), FileKind.RINGS))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("63 bytes");
    }

    @Test
    void a_file_of_the_other_byte_order_is_named_as_such() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(FileHeader.SIZE).order(ByteOrder.nativeOrder());
        buffer.putInt(0, Integer.reverseBytes(FileHeader.MAGIC));

        assertThatThrownBy(() -> FileHeader.verify(buffer, FileKind.RINGS))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("byte order");
    }

    @Test
    void a_file_of_another_format_version_is_refused() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(FileHeader.SIZE).order(ByteOrder.nativeOrder());
        FileHeader.write(buffer, FileKind.RINGS);
        buffer.putInt(FORMAT_VERSION_OFFSET, FileHeader.FORMAT_VERSION + 1);

        assertThatThrownBy(() -> FileHeader.verify(buffer, FileKind.RINGS))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("Format version " + (FileHeader.FORMAT_VERSION + 1));
    }
}
