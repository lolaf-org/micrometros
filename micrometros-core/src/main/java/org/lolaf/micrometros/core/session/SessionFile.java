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

import static org.lolaf.micrometros.core.memory.NativeMemory.INTS;
import static org.lolaf.micrometros.core.memory.NativeMemory.LONGS;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.Optional;

import lombok.Getter;

import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.PayloadReader;
import org.lolaf.micrometros.core.memory.PayloadWriter;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;
import org.lolaf.micrometros.core.ring.FullRingPolicy;

/**
 * The file that describes a session: who the producer is, when it started, the dimensions of its rings
 * and how often it wants snapshots. Written once, apart from its state: zero while the producer writes the file, then open, then closed when the
 * producer stops in order.
 */
public final class SessionFile {

    static final String FILE_NAME = "session";
    private static final int WRITING = 0;
    private static final int OPEN = 1;
    private static final int CLOSED = 2;
    private static final int STATE_OFFSET = FileHeader.SIZE;
    private static final int FULL_RING_POLICY_OFFSET = STATE_OFFSET + Integer.BYTES;
    private static final int START_TIME_OFFSET = FULL_RING_POLICY_OFFSET + Integer.BYTES;
    private static final int PID_OFFSET = START_TIME_OFFSET + Long.BYTES;
    private static final int RING_COUNT_OFFSET = PID_OFFSET + Long.BYTES;
    private static final int RING_CAPACITY_OFFSET = RING_COUNT_OFFSET + Integer.BYTES;
    private static final int SNAPSHOT_INTERVAL_OFFSET = RING_CAPACITY_OFFSET + Integer.BYTES;
    private static final int IDENTITY_LENGTH_OFFSET = SNAPSHOT_INTERVAL_OFFSET + Long.BYTES;
    private static final int IDENTITY_OFFSET = IDENTITY_LENGTH_OFFSET + Integer.BYTES;

    private final ByteBuffer buffer;
    @Getter
    private final ProducerIdentity identity;
    @Getter
    private final FullRingPolicy fullRingPolicy;

    private SessionFile(ByteBuffer buffer) {
        this.buffer = buffer;
        this.identity = readIdentity(buffer);
        this.fullRingPolicy = FullRingPolicy.ofCode((int) INTS.get(buffer, FULL_RING_POLICY_OFFSET));
    }

    static SessionFile create(MemoryProvider memory, SessionSettings settings, long startTimeMillis, long pid) {
        ProducerIdentity identity = settings.identity();
        PayloadWriter payload = new PayloadWriter();
        payload.putString(identity.applicationName());
        payload.putString(identity.instanceName());
        payload.putStringMap(identity.attributes());
        ByteBuffer buffer = memory.create(FILE_NAME, IDENTITY_OFFSET + payload.length());
        FileHeader.write(buffer, FileKind.SESSION);
        INTS.set(buffer, FULL_RING_POLICY_OFFSET, settings.fullRingPolicy().code());
        LONGS.set(buffer, START_TIME_OFFSET, startTimeMillis);
        LONGS.set(buffer, PID_OFFSET, pid);
        INTS.set(buffer, RING_COUNT_OFFSET, settings.ringCount());
        INTS.set(buffer, RING_CAPACITY_OFFSET, settings.ringCapacity());
        LONGS.set(buffer, SNAPSHOT_INTERVAL_OFFSET, settings.snapshotInterval().toNanos());
        INTS.set(buffer, IDENTITY_LENGTH_OFFSET, payload.length());
        payload.copyTo(buffer, IDENTITY_OFFSET);
        INTS.setRelease(buffer, STATE_OFFSET, OPEN);
        return new SessionFile(buffer);
    }

    /**
     * For a consumer that looks at a session whose producer may still be creating it.
     *
     * @return nothing while the file does not exist yet or is still being written
     * @throws UnsupportedFormatException if the session is not one this version reads
     */
    public static Optional<SessionFile> openIfReady(MemoryProvider memory) {
        ByteBuffer buffer;
        try {
            buffer = memory.open(FILE_NAME);
        } catch (UncheckedIOException e) {
            if (e.getCause() instanceof NoSuchFileException) {
                return Optional.empty();
            }
            throw e;
        }
        if (buffer.capacity() < IDENTITY_OFFSET || (int) INTS.getAcquire(buffer, STATE_OFFSET) == WRITING) {
            return Optional.empty();
        }
        FileHeader.verify(buffer, FileKind.SESSION);
        return Optional.of(new SessionFile(buffer));
    }

    /**
     * @return milliseconds since the epoch: the origin of the samples' times
     */
    public long startTimeMillis() {
        return (long) LONGS.get(buffer, START_TIME_OFFSET);
    }

    public long pid() {
        return (long) LONGS.get(buffer, PID_OFFSET);
    }

    /**
     * @return every ring, the shared one included
     */
    public int ringCount() {
        return (int) INTS.get(buffer, RING_COUNT_OFFSET);
    }

    public int ringCapacity() {
        return (int) INTS.get(buffer, RING_CAPACITY_OFFSET);
    }

    /**
     * @return zero if the producer wants no snapshots
     */
    public Duration snapshotInterval() {
        return Duration.ofNanos((long) LONGS.get(buffer, SNAPSHOT_INTERVAL_OFFSET));
    }

    /**
     * Left by a producer that stops in order, so that the consumer does not wait for more.
     */
    public void markClosed() {
        INTS.setRelease(buffer, STATE_OFFSET, CLOSED);
    }

    public boolean isClosed() {
        return (int) INTS.getAcquire(buffer, STATE_OFFSET) == CLOSED;
    }

    private static ProducerIdentity readIdentity(ByteBuffer buffer) {
        int length = (int) INTS.get(buffer, IDENTITY_LENGTH_OFFSET);
        PayloadReader payload = new PayloadReader(buffer, IDENTITY_OFFSET, length);
        return ProducerIdentity.builder()
                .applicationName(payload.getString())
                .instanceName(payload.getString())
                .attributes(payload.getStringMap())
                .build();
    }
}
