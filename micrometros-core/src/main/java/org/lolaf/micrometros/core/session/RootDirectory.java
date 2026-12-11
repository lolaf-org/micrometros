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

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import lombok.experimental.UtilityClass;

/**
 * The directory both sides use when they are given none, so that a producer and a consumer on one machine find
 * each other with no setting.
 */
@UtilityClass
public class RootDirectory {

    private static final String NAME = "micrometros";

    private static final Path SHARED_MEMORY = Paths.get("/dev/shm");

    /**
     * @return a directory in memory where the system has one, so that nothing is written to a disk; in the
     *         temporary directory otherwise
     */
    public static Path byDefault() {
        if (Files.isDirectory(SHARED_MEMORY)) {
            return SHARED_MEMORY.resolve(NAME);
        }
        return Paths.get(System.getProperty("java.io.tmpdir"), NAME);
    }
}
