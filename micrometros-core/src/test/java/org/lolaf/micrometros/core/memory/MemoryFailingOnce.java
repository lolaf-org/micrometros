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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

/**
 * Refuses once to create each of the names it is given, as a full file system would, then creates them.
 */
public final class MemoryFailingOnce implements MemoryProvider {

    private final MemoryProvider memory;

    private final Set<String> namesToRefuse;

    public MemoryFailingOnce(MemoryProvider memory, String... namesToRefuse) {
        this.memory = memory;
        this.namesToRefuse = new HashSet<>(Set.of(namesToRefuse));
    }

    @Override
    public ByteBuffer create(String name, int size) {
        if (namesToRefuse.remove(name)) {
            throw new UncheckedIOException("Cannot create " + name, new IOException("No space left on device"));
        }
        return memory.create(name, size);
    }

    @Override
    public ByteBuffer open(String name) {
        return memory.open(name);
    }
}
