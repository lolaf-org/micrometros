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
package org.lolaf.micrometros.consumer.session;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.session.SessionDirectories;
import org.lolaf.micrometros.core.session.SessionFile;
import org.lolaf.micrometros.core.session.SessionLock;

/**
 * A session as the reader thread holds it, from when it is taken up until it is closed.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ConsumedSession {

    @Getter
    private final Path directory;
    private final SessionFile file;
    private final SessionLock consumerLock;
    private final SessionDrain drain;
    @Getter
    private final SessionTarget target;
    private final SessionHealth health;
    private SessionLock producerLock;
    private boolean readToItsEnd;
    @Getter
    private boolean filesDeleted;
    private boolean failureLogged;

    /**
     * A file that cannot be opened is tried again at the next pass while the producer runs: it may be for lack of file
     * descriptors, which does not last.
     *
     * @param nowMillis  the consumer's time, since the epoch
     * @param lookForEnd whether to look at the producer lock, so not at every pass. It is looked at before the
     *                   rings: they hold nothing more once the producer is gone.
     * @return the catalog events and samples read
     * @throws UncheckedIOException if a file cannot be opened once the producer is gone
     */
    public int drainPass(long nowMillis, boolean lookForEnd) {
        boolean ended = false;
        try {
            ended = lookForEnd && producerEnded();
            int read = drain.pass(nowMillis);
            readToItsEnd = ended;
            return read;
        } catch (UncheckedIOException e) {
            if (ended) {
                throw e;
            }
            logFailure(e);
            return 0;
        }
    }

    /**
     * @return whether the producer closed or died, and all it wrote is read
     */
    public boolean isReadToItsEnd() {
        return readToItsEnd;
    }

    /**
     * @return whether the producer left the closing mark, rather than died
     */
    public boolean producerClosed() {
        return file.isClosed();
    }

    /**
     * Before another session is taken up: the same producer started again may have the same.
     */
    public void removeHealthMeters() {
        health.remove();
    }

    /**
     * Closes the target registry, which publishes what it holds, then deletes the session if it was read to its end,
     * or leaves it to another consumer. Once every recording thread is done with it.
     *
     * @throws UncheckedIOException if a file cannot be deleted
     */
    public void close() {
        try {
            target.close();
        } finally {
            deleteIfReadToItsEnd();
        }
    }

    private void deleteIfReadToItsEnd() {
        try {
            if (readToItsEnd) {
                SessionDirectories.delete(directory);
            }
        } finally {
            releaseLocks();
        }
    }

    private void releaseLocks() {
        consumerLock.close();
        if (producerLock != null) {
            producerLock.close();
        }
    }

    /**
     * Without the producer lock, nothing would ever tell that the producer is gone.
     */
    private boolean producerEnded() {
        Path lockFile = directory.resolve(SessionDirectories.PRODUCER_LOCK);
        producerLock = SessionLock.tryAcquire(lockFile).orElse(null);
        filesDeleted = producerLock == null && Files.notExists(lockFile);
        return producerLock != null || filesDeleted;
    }

    private void logFailure(UncheckedIOException failure) {
        if (!failureLogged) {
            failureLogged = true;
            log.warn("Micrometros cannot read all of {} for now, and tries again. It is not logged again for this"
                    + " session", directory, failure);
        }
    }
}
