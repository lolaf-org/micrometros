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

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Another JVM, for the tests that need a second process: one holds a lock until it is killed, the other looks
 * whether a lock is free.
 */
final class OtherProcess {

    private static final String HOLD = "hold";

    private static final String PROBE = "probe";

    private OtherProcess() {
    }

    /**
     * Returns once the lock is held.
     */
    static Process holdLock(Path file) throws IOException {
        Process process = start(HOLD, file);
        String line = firstLine(process);
        if (!"held".equals(line)) {
            process.destroyForcibly();
            throw new IllegalStateException("The other process did not lock " + file + ": " + line);
        }
        return process;
    }

    static boolean lockIsFree(Path file) throws IOException, InterruptedException {
        Process process = start(PROBE, file);
        String line = firstLine(process);
        process.waitFor();
        return "free".equals(line);
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        try (FileChannel channel = FileChannel.open(Paths.get(args[1]), CREATE, WRITE)) {
            if (HOLD.equals(args[0])) {
                channel.lock();
                System.out.println("held");
                System.out.flush();
                Thread.sleep(Long.MAX_VALUE);
            }
            FileLock lock = channel.tryLock();
            System.out.println(lock == null ? "taken" : "free");
        }
    }

    private static Process start(String mode, Path file) throws IOException {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        return new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), OtherProcess.class.getName(),
                mode, file.toString())
                .redirectErrorStream(true)
                .start();
    }

    private static String firstLine(Process process) throws IOException {
        return new BufferedReader(new InputStreamReader(process.getInputStream(), UTF_8)).readLine();
    }
}
