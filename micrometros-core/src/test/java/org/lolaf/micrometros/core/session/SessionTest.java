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
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lolaf.micrometros.core.catalog.CatalogHandler;
import org.lolaf.micrometros.core.catalog.CatalogReader;
import org.lolaf.micrometros.core.catalog.MeterDefinition;
import org.lolaf.micrometros.core.catalog.MeterType;
import org.lolaf.micrometros.core.counter.CounterRow;
import org.lolaf.micrometros.core.counter.CounterRowsReader;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.polled.PolledRow;
import org.lolaf.micrometros.core.polled.PolledRowsReader;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.ring.RingSetReader;

class SessionTest {

    private static final long START_TIME = 1_796_688_000_000L;

    @TempDir
    Path rootDirectory;

    @Test
    void a_session_is_a_directory_named_after_the_producer_its_process_and_its_start() {
        Session session = Session.create(settings("order gateway/eu", 4).build(), START_TIME);

        assertThat(session.directory())
                .isDirectory()
                .hasParent(rootDirectory)
                .hasFileName("order_gateway_eu-gw-1-" + ProcessHandle.current().pid() + "-" + START_TIME);
    }

    @Test
    void a_consumer_finds_in_the_directory_all_it_needs_to_read_the_session() {
        Session session = Session.create(settings("order-gateway", 4).build(), START_TIME);
        session.rings().ring(2).write(0, 5, 42);
        CounterRow row = session.counterRows().allocate();
        row.add(2, 3);
        session.polledRows().allocate().set(PolledRow.VALUE, 8);
        session.catalog().add(
                MeterDefinition.builder().type(MeterType.COUNTER).name("orders").counterRowIndex(row.index()).build());

        MemoryProvider memory = new MappedFileMemoryProvider(session.directory());
        SessionFile file = SessionFile.openIfReady(memory).orElseThrow();

        assertThat(file.identity().applicationName()).isEqualTo("order-gateway");
        assertThat(file.startTimeMillis()).isEqualTo(START_TIME);
        assertThat(file.pid()).isEqualTo(ProcessHandle.current().pid());
        assertThat(file.fullRingPolicy()).isEqualTo(FullRingPolicy.OVERWRITE_OLDEST);
        assertThat(file.isClosed()).isFalse();
        RingSetReader rings =
                RingSetReader.open(memory, file.ringCount(), file.ringCapacity(), file.fullRingPolicy());
        assertThat(rings.ringCount()).isEqualTo(4);
        assertThat(rings.reader(2).writePosition()).isEqualTo(1);
        assertThat(CatalogReader.open(memory).read(new NoEvents())).isEqualTo(1);
        assertThat(new CounterRowsReader(memory, file.ringCount()).row(0).sum()).isEqualTo(3);
        assertThat(new PolledRowsReader(memory).row(0).get(PolledRow.VALUE)).isEqualTo(8);
    }

    @Test
    void a_session_holds_its_producer_lock_until_closed() {
        Session session = Session.create(settings("order-gateway", 4).build(), START_TIME);
        Path producerLock = session.directory().resolve(SessionDirectories.PRODUCER_LOCK);
        assertThat(SessionLock.tryAcquire(producerLock)).isEmpty();

        session.close();

        assertThat(SessionFile.openIfReady(new MappedFileMemoryProvider(session.directory())))
                .hasValueSatisfying(file -> assertThat(file.isClosed()).isTrue());
        Optional<SessionLock> released = SessionLock.tryAcquire(producerLock);
        assertThat(released).isPresent();
        released.get().close();
    }

    @Test
    void two_sessions_started_in_the_same_millisecond_get_their_own_directories() {
        Session first = Session.create(settings("order-gateway", 4).build(), START_TIME);
        Session second = Session.create(settings("order-gateway", 4).build(), START_TIME);
        Session third = Session.create(settings("order-gateway", 4).build(), START_TIME);

        assertThat(second.directory()).hasFileName(first.directory().getFileName() + "-2");
        assertThat(third.directory()).hasFileName(first.directory().getFileName() + "-3");
    }

    @Test
    void the_root_directory_is_created_when_missing() {
        Path missing = rootDirectory.resolve("not").resolve("yet");

        Session session = Session.create(settings("order-gateway", 4).rootDirectory(missing).build(), START_TIME);

        assertThat(session.directory()).hasParent(missing);
    }

    @Test
    void impossible_dimensions_are_refused_and_leave_nothing_behind() {
        SessionSettings notAPowerOfTwo = settings("order-gateway", 4).ringCapacity(1_000).build();
        SessionSettings segmentTooSmall = settings("order-gateway", 4).catalogSegmentSize(8).build();

        assertThatThrownBy(() -> Session.create(notAPowerOfTwo, START_TIME))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Session.create(segmentTooSmall, START_TIME))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(rootDirectory).isEmptyDirectory();
    }

    @Test
    void a_root_directory_that_cannot_be_one_is_reported() throws IOException {
        Path file = Files.createFile(rootDirectory.resolve("a-file"));
        SessionSettings settings = settings("order-gateway", 4).rootDirectory(file).build();

        assertThatThrownBy(() -> Session.create(settings, START_TIME))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("a-file");
    }

    private SessionSettings.SessionSettingsBuilder settings(String applicationName, int ringCount) {
        return SessionSettings.builder()
                .rootDirectory(rootDirectory)
                .identity(ProducerIdentity.builder().applicationName(applicationName).instanceName("gw-1").build())
                .ringCount(ringCount)
                .ringCapacity(64)
                .fullRingPolicy(FullRingPolicy.OVERWRITE_OLDEST)
                .catalogSegmentSize(4096)
                .counterRowsPerSegment(8)
                .snapshotInterval(Duration.ZERO);
    }

    private static final class NoEvents implements CatalogHandler {

        @Override
        public void meterAdded(int meterIndex, MeterDefinition definition) {
        }

        @Override
        public void meterRemoved(int meterIndex) {
        }
    }
}
