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
package org.lolaf.micrometros.consumer.boot.monitoring;

import java.nio.file.Path;

import lombok.RequiredArgsConstructor;

import org.lolaf.micrometros.consumer.MicrometrosConsumer;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Down when a thread of the consumer failed, which starting it again repairs. Lost samples or a lag do not make it
 * down, as starting again would only lose more.
 */
@RequiredArgsConstructor
public final class ConsumerHealthIndicator implements HealthIndicator {

    private final MicrometrosConsumer consumer;

    private final Path rootDirectory;

    @Override
    public Health health() {
        Health.Builder health = consumer.isRunning()
                ? Health.up()
                : Health.down().withDetail("reason", "a thread of the consumer failed, as its log says");
        return health
                .withDetail("rootDirectory", rootDirectory.toString())
                .withDetail("applications", consumer.sessionCount())
                .build();
    }
}
