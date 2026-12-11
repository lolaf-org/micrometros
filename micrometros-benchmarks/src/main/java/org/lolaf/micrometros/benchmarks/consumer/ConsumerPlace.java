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
package org.lolaf.micrometros.benchmarks.consumer;

import java.nio.file.Path;

/**
 * Where the consumer runs while the producer records.
 */
public enum ConsumerPlace {

    /**
     * No consumer: the rings are written and never read.
     */
    NONE {
        @Override
        RunningConsumer start(Path rootDirectory, int recorders, TargetRegistry target) {
            return new AbsentConsumer();
        }
    },

    SAME_JVM {
        @Override
        RunningConsumer start(Path rootDirectory, int recorders, TargetRegistry target) {
            return new BenchmarkConsumer(rootDirectory, recorders, target);
        }
    },

    OTHER_PROCESS {
        @Override
        RunningConsumer start(Path rootDirectory, int recorders, TargetRegistry target) {
            return RemoteConsumer.start(rootDirectory, recorders, target);
        }
    };

    /**
     * Returns once the consumer runs.
     */
    abstract RunningConsumer start(Path rootDirectory, int recorders, TargetRegistry target);
}
