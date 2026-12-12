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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.experimental.UtilityClass;

import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * Session directories as a whole: their locks, listing and deleting them.
 */
@UtilityClass
public class SessionDirectories {

    /**
     * Held by the producer for its whole life: free, it means the producer is gone.
     */
    public static final String PRODUCER_LOCK = "producer.lock";
    /**
     * Held by the consumer serving the session, and by a producer deleting a dead session.
     */
    public static final String CONSUMER_LOCK = "consumer.lock";
    private static final int DELETE_ATTEMPTS = 3;

    /**
     * @return the sub-directories of the root directory, none if it does not exist
     * @throws UncheckedIOException if it cannot be listed
     */
    public static List<Path> list(Path rootDirectory) {
        try (Stream<Path> files = Files.list(rootDirectory)) {
            return files.filter(Files::isDirectory).collect(Collectors.toList());
        } catch (NoSuchFileException e) {
            return Collections.emptyList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the sessions of " + rootDirectory, e);
        }
    }

    /**
     * For a starting producer, so that the sessions of its application that ended with no consumer to read them do
     * not hold memory for ever. A session a consumer holds is left to it.
     *
     * @return whether the session was dead and is deleted
     * @throws UncheckedIOException if it cannot be locked or deleted
     */
    public static boolean deleteIfDead(Path directory, String applicationName) {
        if (!belongsTo(directory, applicationName)) {
            return false;
        }
        Optional<SessionLock> consumerLock = SessionLock.tryAcquireOrCreate(directory.resolve(CONSUMER_LOCK));
        if (consumerLock.isEmpty()) {
            return false;
        }
        try (SessionLock heldConsumerLock = consumerLock.get()) {
            Optional<SessionLock> producerLock = SessionLock.tryAcquire(directory.resolve(PRODUCER_LOCK));
            if (producerLock.isEmpty()) {
                return false;
            }
            try (SessionLock heldProducerLock = producerLock.get()) {
                delete(directory);
                return true;
            }
        }
    }

    /**
     * Deletes the session file first, so that a consumer looking at the directory meanwhile takes the session for
     * one still being created, and the producer lock last, without which nobody would finish deleting it.
     *
     * @throws UncheckedIOException if a file cannot be deleted
     */
    public static void delete(Path directory) {
        try {
            Files.deleteIfExists(directory.resolve(SessionFile.FILE_NAME));
            deleteWithItsFiles(directory, DELETE_ATTEMPTS);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete the session " + directory, e);
        }
    }

    private static void deleteWithItsFiles(Path directory, int attempts) throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                if (!file.endsWith(PRODUCER_LOCK)) {
                    Files.deleteIfExists(file);
                }
            }
            Files.deleteIfExists(directory.resolve(PRODUCER_LOCK));
            Files.deleteIfExists(directory);
        } catch (NoSuchFileException e) {
            return;
        } catch (DirectoryNotEmptyException e) {
            if (attempts == 1) {
                throw e;
            }
            deleteWithItsFiles(directory, attempts - 1);
        }
    }

    private static boolean belongsTo(Path directory, String applicationName) {
        try {
            return SessionFile.openIfReady(new MappedFileMemoryProvider(directory))
                    .map(file -> file.identity().applicationName().equals(applicationName))
                    .orElse(false);
        } catch (UnsupportedFormatException e) {
            return false;
        }
    }
}
