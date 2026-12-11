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
package org.lolaf.micrometros.consumer.reader;

import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.consumer.session.ConsumedSession;

/**
 * Closes sessions, each on a short-lived thread: a target registry may send what it holds as it closes, and wait
 * for its backend, which must not keep the reader thread from the other sessions. For the reader thread only.
 */
@Slf4j
final class SessionCloser {

    private final List<Thread> closing;

    SessionCloser() {
        this.closing = new ArrayList<>();
    }

    void close(ConsumedSession session) {
        closing.removeIf(thread -> !thread.isAlive());
        Thread thread = new Thread(
                () -> closeNow(session), "micrometros-closer-" + session.directory().getFileName());
        thread.setDaemon(true);
        closing.add(thread);
        thread.start();
    }

    /**
     * Returns once every session is closed.
     */
    void await() {
        try {
            for (Thread thread : closing) {
                thread.join();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeNow(ConsumedSession session) {
        try {
            session.close();
        } catch (RuntimeException e) {
            log.warn("Micrometros cannot close {} properly", session.directory(), e);
        }
    }
}
