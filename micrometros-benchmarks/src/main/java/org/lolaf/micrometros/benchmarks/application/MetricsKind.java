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

/**
 * The ways for an application to have metrics that are compared.
 */
public enum MetricsKind {

    /**
     * No metrics, to subtract from the others.
     */
    NONE {
        @Override
        ApplicationMetrics start() {
            return InProcessMetrics.none();
        }
    },

    PROMETHEUS {
        @Override
        ApplicationMetrics start() {
            return InProcessMetrics.prometheus();
        }
    },

    /**
     * With the consumer in another process.
     */
    MICROMETROS {
        @Override
        ApplicationMetrics start() throws IOException {
            return new MicrometrosMetrics();
        }
    };

    abstract ApplicationMetrics start() throws IOException;
}
