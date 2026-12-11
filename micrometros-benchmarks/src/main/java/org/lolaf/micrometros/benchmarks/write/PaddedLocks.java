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
package org.lolaf.micrometros.benchmarks.write;

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Locks of 64 bits, each alone on two cache lines so that taking one never slows a thread taking another.
 */
final class PaddedLocks {

    private static final int STRIDE = 16;

    private final AtomicLongArray words;

    PaddedLocks(int count) {
        this.words = new AtomicLongArray(count * STRIDE);
    }

    boolean tryLock(int lock) {
        int word = lock * STRIDE;
        return words.get(word) == 0 && words.compareAndSet(word, 0, 1);
    }

    void lock(int lock) {
        while (!tryLock(lock)) {
            Thread.onSpinWait();
        }
    }

    void unlock(int lock) {
        words.setRelease(lock * STRIDE, 0);
    }
}
