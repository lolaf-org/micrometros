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
package org.lolaf.micrometros.registry.ring;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

import org.lolaf.micrometros.core.ring.RingSet;

/**
 * Which thread records through which ring. A thread takes a ring at its first sample and keeps it for life, so
 * that recording finds it without a lock.
 *
 * <p>Java does not tell when a thread ends. An ended owner is therefore looked for only when no ring is left, and
 * its ring goes to the thread asking, which writes after the samples the ended thread left.
 */
@Slf4j
public final class RingAssignments {

    private final AssignedRing[] ownableRings;
    private final AssignedRing sharedRing;
    private final List<WeakReference<Thread>> owners;
    private final ThreadLocal<AssignedRing> assignedRings;
    private boolean exhaustionLogged;

    public RingAssignments(RingSet rings) {
        this.ownableRings = new AssignedRing[rings.sharedRingIndex()];
        for (int ringIndex = 0; ringIndex < ownableRings.length; ringIndex++) {
            ownableRings[ringIndex] = new AssignedRingImpl(rings.ring(ringIndex), ringIndex);
        }
        this.sharedRing = new SharedAssignedRingImpl(rings.sharedRing(), rings.sharedRingIndex());
        this.owners = new ArrayList<>();
        this.assignedRings = ThreadLocal.withInitial(this::assign);
        this.exhaustionLogged = false;
    }

    public AssignedRing ofCurrentThread() {
        return assignedRings.get();
    }

    private synchronized AssignedRing assign() {
        WeakReference<Thread> owner = new WeakReference<>(Thread.currentThread());
        if (owners.size() < ownableRings.length) {
            owners.add(owner);
            return ownableRings[owners.size() - 1];
        }
        for (int ringIndex = 0; ringIndex < ownableRings.length; ringIndex++) {
            if (hasEnded(owners.get(ringIndex).get())) {
                owners.set(ringIndex, owner);
                return ownableRings[ringIndex];
            }
        }
        logExhaustionOnce();
        return sharedRing;
    }

    /**
     * A thread no longer referenced anywhere has ended too: one that runs cannot be collected.
     */
    private static boolean hasEnded(Thread owner) {
        return owner == null || !owner.isAlive();
    }

    private void logExhaustionOnce() {
        if (!exhaustionLogged) {
            exhaustionLogged = true;
            log.warn(
                    "The {} rings of Micrometros are all owned by running threads: {} and the threads after it"
                            + " record through the shared ring, which drops a sample when another thread is writing"
                            + " it. Raise the number of rings in the settings above the number of threads that"
                            + " record",
                    ownableRings.length,
                    Thread.currentThread().getName());
        }
    }
}
