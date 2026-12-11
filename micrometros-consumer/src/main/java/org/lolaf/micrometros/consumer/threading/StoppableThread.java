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
package org.lolaf.micrometros.consumer.threading;

import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * A daemon thread that goes on until it is asked to stop.
 */
public final class StoppableThread {

    private final Thread thread;
    private volatile boolean stopping;

    /**
     * @param task      returns soon after {@link #isStopping()} is true
     * @param onFailure told what the task threw, which ends the thread
     */
    public StoppableThread(String name, Runnable task, Consumer<Throwable> onFailure) {
        this.thread = new Thread(task, name);
        this.thread.setDaemon(true);
        this.thread.setUncaughtExceptionHandler((failed, failure) -> onFailure.accept(failure));
        this.stopping = false;
    }

    public void start() {
        thread.start();
    }

    public boolean isAlive() {
        return thread.isAlive();
    }

    public boolean isStopping() {
        return stopping;
    }

    /**
     * Wakes the thread if it is parked, and returns once it ended.
     */
    public void stop() {
        stopping = true;
        LockSupport.unpark(thread);
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
