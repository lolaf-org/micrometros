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

import static org.lolaf.micrometros.core.memory.NativeMemory.INTS;

import java.nio.ByteBuffer;

import lombok.experimental.UtilityClass;

/**
 * The first bytes of every file. The two sides are deployed and upgraded apart, so it is the format version
 * written here that they agree on, not the version of their jars.
 */
@UtilityClass
public class FileHeader {

    /**
     * A whole cache line, so that what follows starts on one.
     */
    public static final int SIZE = NativeMemory.CACHE_LINE;
    public static final int FORMAT_VERSION = 1;
    static final int MAGIC = 0x4D4D5453;
    private static final int MAGIC_OFFSET = 0;
    private static final int FORMAT_VERSION_OFFSET = 4;
    private static final int KIND_OFFSET = 8;

    public static void write(ByteBuffer buffer, FileKind kind) {
        INTS.set(buffer, MAGIC_OFFSET, MAGIC);
        INTS.set(buffer, FORMAT_VERSION_OFFSET, FORMAT_VERSION);
        INTS.set(buffer, KIND_OFFSET, kind.code());
    }

    /**
     * @throws UnsupportedFormatException if the buffer does not start with the header of a file of that kind
     */
    public static void verify(ByteBuffer buffer, FileKind kind) {
        if (buffer.capacity() < SIZE) {
            throw new UnsupportedFormatException("Not a micrometros file: " + buffer.capacity() + " bytes");
        }
        verifyMagic((int) INTS.get(buffer, MAGIC_OFFSET));
        int formatVersion = (int) INTS.get(buffer, FORMAT_VERSION_OFFSET);
        if (formatVersion != FORMAT_VERSION) {
            throw new UnsupportedFormatException(
                    "Format version " + formatVersion + ", this version reads " + FORMAT_VERSION);
        }
        int kindCode = (int) INTS.get(buffer, KIND_OFFSET);
        if (kindCode != kind.code()) {
            throw new UnsupportedFormatException("File of kind " + kindCode + ", expected " + kind);
        }
    }

    private static void verifyMagic(int magic) {
        if (magic == Integer.reverseBytes(MAGIC)) {
            throw new UnsupportedFormatException("Written by a machine of the other byte order");
        }
        if (magic != MAGIC) {
            throw new UnsupportedFormatException("Not a micrometros file");
        }
    }
}
