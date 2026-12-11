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

/**
 * What a benchmark asks of the consumer in another process, one per line of its standard input, each answered by a
 * number on a line of its standard output.
 */
enum ConsumerRequest {

    /**
     * Followed by a space and the counter's name.
     */
    HEALTH_COUNT,

    SCRAPE,

    CPU_NANOS,

    ALLOCATED_BYTES,

    LIVE_HEAP_BYTES
}
