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
package org.lolaf.micrometros.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.core.ring.FullRingPolicy;
import org.lolaf.micrometros.core.session.RootDirectory;

class MicrometrosSettingsTest {

    @Test
    void only_the_application_name_has_to_be_given() {
        MicrometrosSettings settings = MicrometrosSettings.builder().applicationName("order-gateway").build();

        assertThat(settings.instanceName()).isNotBlank();
        assertThat(settings.attributes()).isEmpty();
        assertThat(settings.rootDirectory()).isEqualTo(RootDirectory.byDefault()).hasFileName("micrometros");
        assertThat(settings.rings()).isEqualTo(64);
        assertThat(settings.ringCapacity()).isEqualTo(4096);
        assertThat(settings.fullRingPolicy()).isEqualTo(FullRingPolicy.OVERWRITE_OLDEST);
        assertThat(settings.cachedClock()).isFalse();
        assertThat(settings.cachedClockPrecision()).isEqualTo(Duration.ofMillis(10));
        assertThat(settings.pollingInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(settings.snapshotInterval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void settings_without_an_application_name_cannot_be_built() {
        assertThatThrownBy(() -> MicrometrosSettings.builder().build()).isInstanceOf(NullPointerException.class);
    }
}
