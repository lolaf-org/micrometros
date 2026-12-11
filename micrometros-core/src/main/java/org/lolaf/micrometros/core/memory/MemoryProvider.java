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

/**
 * Where the buffers a producer and its consumer share come from. The rings, the cells and the catalog only see
 * buffers, so memory with no file behind it is one more implementation.
 */
public interface MemoryProvider {

    /**
     * @return a new buffer filled with zeros whose memory is already reserved, so that writing to it later cannot
     *         fail for lack of space
     * @throws UncheckedIOException if the name is taken or the memory cannot be reserved
     */
    ByteBuffer create(String name, int size);

    /**
     * @return a buffer over the memory created under that name, possibly by another process
     * @throws UncheckedIOException if there is none
     */
    ByteBuffer open(String name);
}
