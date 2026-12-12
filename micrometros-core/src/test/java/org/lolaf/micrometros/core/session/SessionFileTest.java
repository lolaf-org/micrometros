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

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;
import org.lolaf.micrometros.core.ring.FullRingPolicy;

class SessionFileTest {

    private static final int FULL_RING_POLICY_OFFSET = FileHeader.SIZE + Integer.BYTES;

    private static final ProducerIdentity IDENTITY = ProducerIdentity.builder()
            .applicationName("order-gateway")
            .instanceName("gw-1")
            .attribute("service.version", "1.4.2")
            .attribute("deployment.environment", "prod")
            .build();

    @TempDir
    Path directory;

    @Test
    void the_consumer_reads_what_the_producer_described() {
        createSession(IDENTITY);

        SessionFile opened = SessionFile.openIfReady(memory()).orElseThrow();

        assertThat(opened.identity()).isEqualTo(IDENTITY);
        assertThat(opened.identity().attributes()).containsExactly(
                Map.entry("service.version", "1.4.2"), Map.entry("deployment.environment", "prod"));
        assertThat(opened.startTimeMillis()).isEqualTo(1_796_688_000_000L);
        assertThat(opened.pid()).isEqualTo(4_242L);
        assertThat(opened.ringCount()).isEqualTo(65);
        assertThat(opened.ringCapacity()).isEqualTo(16_384);
        assertThat(opened.fullRingPolicy()).isEqualTo(FullRingPolicy.DROP_NEWEST);
        assertThat(opened.snapshotInterval()).isEqualTo(Duration.ofMillis(2_500));
    }

    @Test
    void a_producer_can_describe_itself_without_attributes() {
        ProducerIdentity identity =
                ProducerIdentity.builder().applicationName("order-gateway").instanceName("gw-1").build();
        createSession(identity);

        assertThat(SessionFile.openIfReady(memory()).orElseThrow().identity()).isEqualTo(identity);
    }

    @Test
    void the_consumer_sees_the_mark_of_a_producer_that_closed() {
        SessionFile created = createSession(IDENTITY);
        SessionFile opened = SessionFile.openIfReady(memory()).orElseThrow();
        assertThat(created.isClosed()).isFalse();
        assertThat(opened.isClosed()).isFalse();

        created.markClosed();

        assertThat(opened.isClosed()).isTrue();
    }

    @Test
    void a_session_whose_file_is_whole_is_ready() {
        createSession(IDENTITY);

        assertThat(SessionFile.openIfReady(memory())).hasValueSatisfying(
                opened -> assertThat(opened.identity()).isEqualTo(IDENTITY));
    }

    @Test
    void a_session_whose_file_does_not_exist_yet_is_not_ready() {
        assertThat(SessionFile.openIfReady(memory())).isEmpty();
    }

    @Test
    void a_session_whose_file_is_still_being_written_is_not_ready() {
        memory().create("session", 256);

        assertThat(SessionFile.openIfReady(memory())).isEmpty();
    }

    @Test
    void a_file_that_is_not_a_session_is_refused() {
        ByteBuffer rings = memory().create("session", 256);
        FileHeader.write(rings, FileKind.RINGS);
        rings.putInt(FileHeader.SIZE, 1);

        assertThatThrownBy(() -> SessionFile.openIfReady(memory())).isInstanceOf(UnsupportedFormatException.class);
    }

    @Test
    void a_session_with_a_policy_this_version_does_not_know_is_refused() {
        createSession(IDENTITY);
        memory().open("session").putInt(FULL_RING_POLICY_OFFSET, 99);

        assertThatThrownBy(() -> SessionFile.openIfReady(memory()).orElseThrow())
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("Unknown full-ring policy 99");
    }

    private SessionFile createSession(ProducerIdentity identity) {
        SessionSettings settings = SessionSettings.builder()
                .rootDirectory(directory)
                .identity(identity)
                .ringCount(65)
                .ringCapacity(16_384)
                .fullRingPolicy(FullRingPolicy.DROP_NEWEST)
                .snapshotInterval(Duration.ofMillis(2_500))
                .build();
        return SessionFile.create(memory(), settings, 1_796_688_000_000L, 4_242L);
    }

    private MemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }
}
