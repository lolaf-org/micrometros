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
import java.nio.channels.ClosedByInterruptException;

import lombok.experimental.UtilityClass;

/**
 * Has file operations succeed on an interrupted thread, whose channels Java closes. The application registers meters on
 * any thread, and one that failed for that would record nothing for good.
 */
@UtilityClass
class Uninterrupted {

    /**
     * Leaves the thread interrupted if it was, or if it was meanwhile.
     *
     * @param operation made again if an interrupt stops it, so it must leave nothing behind when it fails
     */
    static <T> T call(FileOperation<T> operation) throws IOException {
        boolean interrupted = Thread.interrupted();
        try {
            while (true) {
                try {
                    return operation.call();
                } catch (ClosedByInterruptException e) {
                    interrupted = Thread.interrupted();
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * An operation on files.
     */
    @FunctionalInterface
    interface FileOperation<T> {

        T call() throws IOException;
    }
}
