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

import java.util.Map;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

/**
 * Who a producer is, for the consumer to name what it exports.
 */
@Value
@Builder
public class ProducerIdentity {

    /**
     * The name the application gave itself, shared by all its instances.
     */
    @NonNull
    String applicationName;

    /**
     * Tells apart two instances of the application; the host name unless the application chose another.
     */
    @NonNull
    String instanceName;

    /**
     * Free descriptions of the application, such as its version or its environment.
     */
    @Singular
    Map<String, String> attributes;
}
