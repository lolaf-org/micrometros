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
package org.lolaf.micrometros.core.session;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.Optional;

/**
 * A lock on a file of a session directory, which the system releases when its process dies, however it dies. A
 * file locked in this JVM is never opened again here: on Linux, closing any channel on a file releases every lock
 * the process holds on it, so a consumer in the producer's JVM would free the producer's lock. Every lock on a
 * session's files therefore goes through this class.
 */
public final class SessionLock implements AutoCloseable {

    /**
     * Files are known as held by a system property each, as class loaders may have each its copy of this class.
     */
    private static final String HELD_PROPERTY_PREFIX = "org.lolaf.micrometros.held.";

    /**
     * What the file is known by in this JVM, whatever the links that lead to it.
     */
    private final Path realFile;
    private final FileLock lock;

    private SessionLock(Path realFile, FileLock lock) {
        this.realFile = realFile;
        this.lock = lock;
    }

    /**
     * Creates the file already locked, so that no process ever sees it unlocked and takes its owner for dead. It is
     * locked under another name, then renamed.
     *
     * @throws UncheckedIOException if the file cannot be created or locked
     */
    public static SessionLock createLocked(Path file) {
        try {
            Path realFile = realFile(file);
            Path unpublished = realFile.resolveSibling(realFile.getFileName() + ".new");
            SessionLock lock = lock(unpublished, realFile, CREATE_NEW, WRITE)
                    .orElseThrow(() -> new IOException("Already locked"));
            try {
                Files.move(unpublished, realFile, ATOMIC_MOVE);
            } catch (IOException e) {
                lock.close();
                throw e;
            }
            return lock;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create the lock " + file, e);
        }
    }

    /**
     * @return the lock, or nothing if this process or another holds it, or if the file does not exist
     * @throws UncheckedIOException if the file cannot be opened or locked
     */
    public static Optional<SessionLock> tryAcquire(Path file) {
        return tryAcquire(file, WRITE);
    }

    /**
     * Creates the file if it does not exist.
     *
     * @return the lock, or nothing if this process or another holds it, or if the file's directory does not exist
     * @throws UncheckedIOException if the file cannot be created, opened or locked
     */
    public static Optional<SessionLock> tryAcquireOrCreate(Path file) {
        return tryAcquire(file, CREATE, WRITE);
    }

    private static Optional<SessionLock> tryAcquire(Path file, OpenOption... options) {
        try {
            Path realFile = realFile(file);
            return lock(realFile, realFile, options);
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot lock " + file, e);
        }
    }

    private static Path realFile(Path file) throws IOException {
        return file.getParent().toRealPath().resolve(file.getFileName());
    }

    private static Optional<SessionLock> lock(Path openedFile, Path realFile, OpenOption... options)
            throws IOException {
        if (System.getProperties().putIfAbsent(heldProperty(realFile), "true") != null) {
            return Optional.empty();
        }
        FileChannel channel = null;
        FileLock lock = null;
        try {
            channel = FileChannel.open(openedFile, options);
            lock = channel.tryLock();
        } finally {
            if (lock == null) {
                try {
                    closeIfOpened(channel);
                } finally {
                    System.clearProperty(heldProperty(realFile));
                }
            }
        }
        return Optional.ofNullable(lock).map(held -> new SessionLock(realFile, held));
    }

    private static String heldProperty(Path realFile) {
        return HELD_PROPERTY_PREFIX + realFile;
    }

    private static void closeIfOpened(FileChannel channel) throws IOException {
        if (channel != null) {
            channel.close();
        }
    }

    /**
     * Releases the lock. The file stays.
     */
    @Override
    public void close() {
        if (!lock.isValid()) {
            return;
        }
        try {
            lock.acquiredBy().close();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot release the lock on " + realFile, e);
        } finally {
            System.clearProperty(heldProperty(realFile));
        }
    }
}
