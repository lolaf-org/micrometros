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
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

import lombok.experimental.UtilityClass;

/**
 * Writes, for each case of the {@link ApplicationCost} runs, the median of every measurement and its range: one run
 * is too noisy to compare.
 */
@UtilityClass
public class ApplicationCostSummary {

    private static final int CASE_COLUMNS = 2;

    public static void main(String[] args) throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(args[0]));
        Map<String, List<double[]>> runsByCase = new LinkedHashMap<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] cells = line.split(",");
            runsByCase.computeIfAbsent(cells[0] + "," + cells[1], key -> new ArrayList<>())
                    .add(Arrays.stream(cells, CASE_COLUMNS, cells.length).mapToDouble(Double::parseDouble).toArray());
        }
        List<String> summary = new ArrayList<>();
        summary.add(lines.get(0) + ",runs");
        runsByCase.forEach((key, runs) -> summary.add(summarize(key, runs)));
        Files.write(Paths.get(args[1]), summary);
        summary.forEach(System.out::println);
    }

    private static String summarize(String key, List<double[]> runs) {
        StringJoiner line = new StringJoiner(",").add(key);
        for (int column = 0; column < runs.get(0).length; column++) {
            int measurement = column;
            double[] values = runs.stream().mapToDouble(run -> run[measurement]).sorted().toArray();
            line.add(String.format(Locale.ROOT, "%.1f (%.1f to %.1f)",
                    median(values), values[0], values[values.length - 1]));
        }
        return line.add(Integer.toString(runs.size())).toString();
    }

    private static double median(double[] sorted) {
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }
}
