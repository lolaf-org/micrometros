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
package org.lolaf.micrometros.benchmarks.write;

/**
 * The ways of writing compared.
 */
public enum WriteStrategy {

    OWN_RING {
        @Override
        SampleWriter create(int meters) {
            return new OwnRingWriter(OWN_RINGS, CAPACITY);
        }
    },

    RING_POOL {
        @Override
        SampleWriter create(int meters) {
            return new RingPoolWriter(POOL_RINGS, CAPACITY);
        }
    },

    RING_PER_METER {
        @Override
        SampleWriter create(int meters) {
            return new RingPerMeterWriter(meters, CAPACITY);
        }
    };

    /**
     * The registry's default.
     */
    private static final int OWN_RINGS = 64;

    /**
     * About twice the cores of the machine the comparison first ran on.
     */
    private static final int POOL_RINGS = 32;

    private static final int CAPACITY = 4096;

    abstract SampleWriter create(int meters);
}
