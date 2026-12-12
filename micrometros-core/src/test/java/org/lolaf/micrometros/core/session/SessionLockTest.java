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

import static java.nio.file.StandardOpenOption.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionLockTest {

    private static final int LOCKS_CREATED = 500;

    @TempDir
    Path directory;

    @Test
    void a_lock_held_in_this_jvm_is_not_given_twice_and_asking_again_does_not_release_it() throws Exception {
        Path file = directory.resolve("producer.lock");
        SessionLock lock = SessionLock.tryAcquireOrCreate(file).orElseThrow();

        assertThat(SessionLock.tryAcquireOrCreate(file)).isEmpty();
        assertThat(OtherProcess.lockIsFree(file)).isFalse();

        lock.close();
        assertThat(OtherProcess.lockIsFree(file)).isTrue();
    }

    @Test
    void a_released_lock_can_be_acquired_again() {
        Path file = directory.resolve("producer.lock");
        SessionLock.tryAcquireOrCreate(file).orElseThrow().close();

        Optional<SessionLock> again = SessionLock.tryAcquire(file);

        assertThat(again).isPresent();
        again.get().close();
        again.get().close();
    }

    @Test
    void the_lock_of_a_process_that_is_killed_is_free() throws Exception {
        Path file = directory.resolve("producer.lock");
        Process other = OtherProcess.holdLock(file);
        try {
            assertThat(SessionLock.tryAcquire(file)).isEmpty();
        } finally {
            other.destroyForcibly().waitFor();
        }

        Optional<SessionLock> lock = SessionLock.tryAcquire(file);

        assertThat(lock).isPresent();
        lock.get().close();
    }

    @Test
    void a_missing_file_is_no_lock_unless_created() {
        Path file = directory.resolve("producer.lock");

        assertThat(SessionLock.tryAcquire(file)).isEmpty();
        assertThat(file).doesNotExist();
        assertThat(SessionLock.tryAcquireOrCreate(directory.resolve("gone").resolve("consumer.lock"))).isEmpty();
    }

    @Test
    void an_unlocked_file_is_held_once_acquired() throws IOException, InterruptedException {
        Path file = directory.resolve("consumer.lock");

        SessionLock lock = SessionLock.tryAcquireOrCreate(file).orElseThrow();

        assertThat(file).exists();
        assertThat(OtherProcess.lockIsFree(file)).isFalse();
        lock.close();
    }

    @Test
    void a_lock_created_locked_is_held_until_closed() throws Exception {
        Path file = directory.resolve("producer.lock");

        SessionLock lock = SessionLock.createLocked(file);

        assertThat(directory.toFile().list()).containsExactly("producer.lock");
        assertThat(SessionLock.tryAcquire(file)).isEmpty();
        assertThat(OtherProcess.lockIsFree(file)).isFalse();

        lock.close();
        assertThat(OtherProcess.lockIsFree(file)).isTrue();
    }

    @Test
    void a_lock_that_cannot_be_created_locked_leaves_its_file_free() throws Exception {
        Path file = directory.resolve("producer.lock");
        Files.createFile(directory.resolve("producer.lock.new"));

        assertThatThrownBy(() -> SessionLock.createLocked(file)).isInstanceOf(UncheckedIOException.class);

        assertThat(file).doesNotExist();
        SessionLock.tryAcquireOrCreate(file).orElseThrow().close();
    }

    @Test
    void an_interrupted_thread_creates_and_acquires_locks_and_stays_interrupted() throws Exception {
        Path file = directory.resolve("producer.lock");

        Thread.currentThread().interrupt();
        SessionLock created = SessionLock.createLocked(file);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(OtherProcess.lockIsFree(file)).isFalse();
        created.close();

        Thread.currentThread().interrupt();
        Optional<SessionLock> acquired = SessionLock.tryAcquire(file);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(acquired).isPresent();
        acquired.get().close();
    }

    /**
     * As when two web applications of one server each have the library.
     */
    @Test
    void another_copy_of_the_library_in_this_jvm_does_not_release_the_lock() throws Exception {
        Path file = directory.resolve("producer.lock");
        SessionLock lock = SessionLock.createLocked(file);
        URL library = SessionLock.class.getProtectionDomain().getCodeSource().getLocation();

        try (URLClassLoader otherLoader =
                new URLClassLoader(new URL[] {library}, ClassLoader.getPlatformClassLoader())) {
            Class<?> otherCopy = otherLoader.loadClass(SessionLock.class.getName());
            assertThat(otherCopy).isNotSameAs(SessionLock.class);
            Method tryAcquire = otherCopy.getMethod("tryAcquire", Path.class);

            assertThat(tryAcquire.invoke(null, file)).isEqualTo(Optional.empty());

            assertThat(OtherProcess.lockIsFree(file)).isFalse();
            lock.close();
            assertThat((Optional<?>) tryAcquire.invoke(null, file)).isPresent();
        }
    }

    /**
     * Tries the locks through channels of its own, as another process would: one found free would have its owner
     * taken for dead.
     */
    @Test
    void a_lock_created_locked_is_never_seen_free() throws Exception {
        List<SessionLock> locks = new ArrayList<>();
        AtomicReference<Path> beingCreated = new AtomicReference<>(lockNumber(0));
        AtomicInteger seen = new AtomicInteger();
        AtomicInteger seenFree = new AtomicInteger();
        Thread otherProcess = new Thread(() -> {
            Path lastSeen = null;
            for (Path file = lockNumber(0); file != null; file = beingCreated.get()) {
                if (!file.equals(lastSeen) && Files.exists(file)) {
                    lastSeen = file;
                    seen.incrementAndGet();
                    seenFree.addAndGet(isFree(file) ? 1 : 0);
                }
            }
        });
        otherProcess.start();

        for (int number = 0; number < LOCKS_CREATED; number++) {
            beingCreated.set(lockNumber(number));
            locks.add(SessionLock.createLocked(lockNumber(number)));
        }

        beingCreated.set(null);
        otherProcess.join();
        locks.forEach(SessionLock::close);
        assertThat(seen).hasPositiveValue();
        assertThat(seenFree).hasValue(0);
    }

    private Path lockNumber(int number) {
        return directory.resolve(number + ".lock");
    }

    private static boolean isFree(Path file) {
        try (FileChannel channel = FileChannel.open(file, WRITE)) {
            return channel.tryLock() != null;
        } catch (OverlappingFileLockException e) {
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
