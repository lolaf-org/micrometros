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
package org.lolaf.micrometros.consumer.exporting;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Tells the applications that patterns name, where {@code *} stands for any characters.
 */
final class ApplicationMatcher {

    private final List<String> patterns;
    private final Pattern anyPattern;

    ApplicationMatcher(List<String> patterns) {
        this.patterns = patterns;
        this.anyPattern = Pattern.compile(
                patterns.stream().map(ApplicationMatcher::regex).collect(Collectors.joining("|")));
    }

    boolean matches(String applicationName) {
        return !patterns.isEmpty() && anyPattern.matcher(applicationName).matches();
    }

    @Override
    public String toString() {
        return String.join(", ", patterns);
    }

    private static String regex(String pattern) {
        return Arrays.stream(pattern.strip().split("\\*", -1))
                .map(Pattern::quote)
                .collect(Collectors.joining(".*"));
    }
}