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
package org.lolaf.micrometros.benchmarks.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Where the results go, which several runs may add to.
 */
final class CsvFile {

    private final Path file;

    CsvFile(String file, String header) throws IOException {
        this.file = Paths.get(file);
        if (Files.notExists(this.file)) {
            Files.write(this.file, List.of(header));
        }
    }

    void append(String line) throws IOException {
        Files.write(file, List.of(line), StandardOpenOption.APPEND);
        System.out.println(line);
    }
}
