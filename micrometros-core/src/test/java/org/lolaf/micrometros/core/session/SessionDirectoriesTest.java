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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.ring.FullRingPolicy;

class SessionDirectoriesTest {

    private static final long START_TIME = 1_796_688_000_000L;

    @TempDir
    Path rootDirectory;

    @Test
    void the_sessions_are_the_sub_directories_of_the_root_directory() throws IOException {
        Path session = Files.createDirectory(rootDirectory.resolve("orders-1"));
        Files.createFile(rootDirectory.resolve("a-file"));

        assertThat(SessionDirectories.list(rootDirectory)).containsExactly(session);
        assertThat(SessionDirectories.list(rootDirectory.resolve("missing"))).isEmpty();
    }

    @Test
    void deleting_a_session_deletes_its_directory() {
        Session session = session("orders");
        session.close();

        SessionDirectories.delete(session.directory());

        assertThat(session.directory()).doesNotExist();
    }

    /**
     * Without it, nobody would finish deleting the session.
     */
    @Test
    void a_session_not_deleted_whole_keeps_its_producer_lock() throws IOException {
        Session session = session("orders");
        session.close();
        Files.createFile(Files.createDirectory(session.directory().resolve("a-directory")).resolve("a-file"));

        assertThatThrownBy(() -> SessionDirectories.delete(session.directory()))
                .isInstanceOf(UncheckedIOException.class);

        assertThat(session.directory().resolve("session")).doesNotExist();
        assertThat(session.directory().resolve(SessionDirectories.PRODUCER_LOCK)).exists();
    }

    @Test
    void a_closed_session_of_the_application_is_deleted() {
        Session session = session("orders");
        session.close();

        assertThat(SessionDirectories.deleteIfDead(session.directory(), "orders")).isTrue();

        assertThat(session.directory()).doesNotExist();
    }

    @Test
    void a_running_session_is_kept() {
        Session session = session("orders");

        assertThat(SessionDirectories.deleteIfDead(session.directory(), "orders")).isFalse();

        assertThat(session.directory()).exists();
    }

    @Test
    void a_session_of_another_application_is_kept() {
        Session session = session("billing");
        session.close();

        assertThat(SessionDirectories.deleteIfDead(session.directory(), "orders")).isFalse();

        assertThat(session.directory()).exists();
    }

    @Test
    void a_session_a_consumer_holds_is_left_to_it() {
        Session session = session("orders");
        session.close();
        SessionLock consumerLock = SessionLock.tryAcquireOrCreate(
                session.directory().resolve(SessionDirectories.CONSUMER_LOCK)).orElseThrow();

        assertThat(SessionDirectories.deleteIfDead(session.directory(), "orders")).isFalse();

        assertThat(session.directory()).exists();
        consumerLock.close();
    }

    @Test
    void a_directory_that_is_not_a_session_is_kept() throws IOException {
        Path directory = Files.createDirectory(rootDirectory.resolve("orders"));

        assertThat(SessionDirectories.deleteIfDead(directory, "orders")).isFalse();

        assertThat(directory).exists();
    }

    private Session session(String applicationName) {
        return Session.create(SessionSettings.builder()
                .rootDirectory(rootDirectory)
                .identity(ProducerIdentity.builder().applicationName(applicationName).instanceName("gw-1").build())
                .ringCount(2)
                .ringCapacity(64)
                .fullRingPolicy(FullRingPolicy.OVERWRITE_OLDEST)
                .catalogSegmentSize(4096)
                .counterRowsPerSegment(8)
                .snapshotInterval(Duration.ZERO)
                .build(), START_TIME);
    }
}
