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
package org.lolaf.micrometros.core.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.lolaf.micrometros.core.memory.FileHeader;
import org.lolaf.micrometros.core.memory.FileKind;
import org.lolaf.micrometros.core.memory.MappedFileMemoryProvider;
import org.lolaf.micrometros.core.memory.MemoryFailingOnce;
import org.lolaf.micrometros.core.memory.MemoryProvider;
import org.lolaf.micrometros.core.memory.UnsupportedFormatException;

/**
 * Every test writes through one mapping of the files and reads through another, as a producer and a consumer do.
 */
class CatalogTest {

    private static final int SEGMENT_SIZE = 4096;

    private static final int SMALL_SEGMENT_SIZE = 512;

    private static final int FIRST_EVENT_OFFSET = FileHeader.SIZE;

    @TempDir
    Path directory;

    @Test
    void a_meter_reaches_the_consumer_as_the_application_defined_it() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();

        int meterIndex = catalog.add(timer("commande.durée"));

        assertThat(CatalogReader.open(memory()).read(events)).isEqualTo(1);
        assertThat(meterIndex).isZero();
        assertThat(events.definitions()).containsOnlyKeys(0);
        MeterDefinition definition = events.definitions().get(0);
        assertThat(definition).isEqualTo(timer("commande.durée"));
        assertThat(definition.tags()).containsExactly(Map.entry("region", "日本"), Map.entry("side", "buy"));
        assertThat(definition.distribution().percentiles()).containsExactly(0.5, 0.99);
        assertThat(definition.distribution().expiry()).isEqualTo(Duration.ofMinutes(2));
    }

    @Test
    void a_distribution_summary_carries_its_scale() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();
        MeterDefinition summary = MeterDefinition.builder()
                .type(MeterType.DISTRIBUTION_SUMMARY)
                .name("order.size")
                .baseUnit("bytes")
                .distribution(DistributionDefinition.builder().build())
                .scale(0.001)
                .build();

        catalog.add(summary);
        CatalogReader.open(memory()).read(events);

        assertThat(events.definitions().get(0)).isEqualTo(summary);
        assertThat(events.definitions().get(0).scale()).isEqualTo(0.001);
        assertThat(events.definitions().get(0).distribution())
                .as("what the application left unset stays unset")
                .hasAllNullFieldsOrProperties();
    }

    @ParameterizedTest
    @EnumSource(names = {"TIMER", "DISTRIBUTION_SUMMARY"})
    void a_meter_with_snapshots_carries_its_row(MeterType type) {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();
        MeterDefinition withSnapshots = MeterDefinition.builder()
                .type(type)
                .name("orders")
                .distribution(DistributionDefinition.builder().build())
                .snapshotRowIndex(600)
                .build();

        catalog.add(withSnapshots);
        catalog.add(counter("after", 1));
        CatalogReader.open(memory()).read(events);

        assertThat(events.definitions().get(0)).isEqualTo(withSnapshots);
        assertThat(events.definitions().get(1).name()).isEqualTo("after");
    }

    @Test
    void a_counter_carries_its_row_and_nothing_it_was_not_given() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();

        catalog.add(counter("orders", 5));
        CatalogReader.open(memory()).read(events);

        MeterDefinition definition = events.definitions().get(0);
        assertThat(definition.type()).isEqualTo(MeterType.COUNTER);
        assertThat(definition.counterRowIndex()).isEqualTo(5);
        assertThat(definition.description()).isNull();
        assertThat(definition.baseUnit()).isNull();
        assertThat(definition.tags()).isEmpty();
        assertThat(definition.distribution()).isNull();
    }

    @ParameterizedTest
    @EnumSource(names = {"GAUGE", "TIME_GAUGE", "FUNCTION_COUNTER", "FUNCTION_TIMER", "LONG_TASK_TIMER"})
    void a_polled_meter_carries_its_row(MeterType type) {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();
        MeterDefinition polled = MeterDefinition.builder()
                .type(type)
                .name("jvm.memory.used")
                .description("The memory used")
                .baseUnit("bytes")
                .tag("area", "heap")
                .polledRowIndex(600)
                .build();

        catalog.add(polled);
        catalog.add(counter("after", 1));
        CatalogReader.open(memory()).read(events);

        assertThat(events.definitions().get(0)).isEqualTo(polled);
        assertThat(events.definitions().get(1).name()).isEqualTo("after");
    }

    @Test
    void events_are_replayed_in_order_and_an_index_is_never_given_again() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();

        int first = catalog.add(counter("first", 0));
        int second = catalog.add(counter("second", 1));
        catalog.remove(first);
        int third = catalog.add(counter("first", 2));

        assertThat(CatalogReader.open(memory()).read(events)).isEqualTo(4);
        assertThat(List.of(first, second, third)).containsExactly(0, 1, 2);
        assertThat(events.events()).containsExactly("added 0 first", "added 1 second", "removed 0", "added 2 first");
    }

    @Test
    void a_reader_is_handed_each_event_once_as_it_comes() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        CatalogReader reader = CatalogReader.open(memory());
        CollectedEvents events = new CollectedEvents();

        assertThat(reader.read(events)).isZero();
        catalog.add(counter("first", 0));
        assertThat(reader.read(events)).isEqualTo(1);
        assertThat(reader.read(events)).isZero();
        catalog.add(counter("second", 1));
        catalog.remove(0);
        assertThat(reader.read(events)).isEqualTo(2);

        assertThat(events.events()).containsExactly("added 0 first", "added 1 second", "removed 0");
    }

    @Test
    void a_new_reader_replays_the_catalog_from_its_first_event() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        catalog.add(counter("first", 0));
        CatalogReader.open(memory()).read(new CollectedEvents());
        catalog.add(counter("second", 1));
        CollectedEvents events = new CollectedEvents();

        CatalogReader.open(memory()).read(events);

        assertThat(events.events()).containsExactly("added 0 first", "added 1 second");
    }

    @Test
    void the_catalog_goes_on_in_new_segments() {
        Catalog catalog = Catalog.create(memory(), SMALL_SEGMENT_SIZE);
        CatalogReader followingReader = CatalogReader.open(memory());
        CollectedEvents followed = new CollectedEvents();
        List<String> expected = new ArrayList<>();

        for (int meter = 0; meter < 30; meter++) {
            catalog.add(timer("timer." + meter));
            expected.add("added " + meter + " timer." + meter);
            followingReader.read(followed);
        }
        catalog.remove(7);
        expected.add("removed 7");
        followingReader.read(followed);
        CollectedEvents replayed = new CollectedEvents();
        CatalogReader.open(memory()).read(replayed);

        assertThat(directory.resolve("catalog-9")).exists();
        assertThat(followed.events()).containsExactlyElementsOf(expected);
        assertThat(replayed.events()).containsExactlyElementsOf(expected);
        assertThat(replayed.definitions().get(29)).isEqualTo(timer("timer.29"));
    }

    @Test
    void a_definition_longer_than_the_writer_first_holds_is_carried_whole() {
        Catalog catalog = Catalog.create(memory(), 4 * SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();
        String longName = "n".repeat(5_000);

        catalog.add(counter(longName, 0));
        catalog.add(counter("after", 1));
        CatalogReader.open(memory()).read(events);

        assertThat(events.definitions().get(0).name()).isEqualTo(longName);
        assertThat(events.definitions().get(1).name()).isEqualTo("after");
    }

    @Test
    void a_definition_larger_than_a_segment_is_refused_and_takes_no_index() {
        Catalog catalog = Catalog.create(memory(), SMALL_SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();

        assertThatThrownBy(() -> catalog.add(counter("n".repeat(1_000), 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not fit in a catalog segment of 512");
        int next = catalog.add(counter("small", 0));
        CatalogReader.open(memory()).read(events);

        assertThat(next).isZero();
        assertThat(events.events()).containsExactly("added 0 small");
    }

    @Test
    void a_segment_that_cannot_be_created_leaves_the_catalog_usable() {
        MemoryProvider failingOnce = new MemoryFailingOnce(memory(), "catalog-1");
        Catalog catalog = Catalog.create(failingOnce, SMALL_SEGMENT_SIZE);
        CollectedEvents events = new CollectedEvents();
        catalog.add(timer("first"));
        catalog.add(timer("second"));

        assertThatThrownBy(() -> catalog.add(timer("third"))).isInstanceOf(UncheckedIOException.class);
        catalog.remove(0);
        int next = catalog.add(timer("fourth"));
        CatalogReader.open(memory()).read(events);

        assertThat(next).isEqualTo(2);
        assertThat(events.events())
                .containsExactly("added 0 first", "added 1 second", "removed 0", "added 2 fourth");
    }

    @Test
    void threads_adding_meters_at_once_each_get_their_own_index() throws Exception {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        Map<Integer, String> namesByIndex = new ConcurrentHashMap<>();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            String prefix = "thread." + thread + ".";
            threads.add(new Thread(() -> {
                for (int meter = 0; meter < 200; meter++) {
                    namesByIndex.put(catalog.add(counter(prefix + meter, 0)), prefix + meter);
                }
            }));
        }

        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
        CollectedEvents events = new CollectedEvents();
        CatalogReader.open(memory()).read(events);

        assertThat(namesByIndex).hasSize(800);
        assertThat(events.definitions()).hasSize(800);
        events.definitions().forEach(
                (meterIndex, definition) -> assertThat(definition.name()).isEqualTo(namesByIndex.get(meterIndex)));
    }

    @Test
    void removing_a_meter_never_added_is_refused() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        catalog.add(counter("only", 0));

        assertThatThrownBy(() -> catalog.remove(1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> catalog.remove(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_timer_without_its_distribution_is_refused() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        MeterDefinition timer = MeterDefinition.builder().type(MeterType.TIMER).name("incomplete").build();

        assertThatThrownBy(() -> catalog.add(timer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("incomplete");
        assertThat(CatalogReader.open(memory()).read(new CollectedEvents())).isZero();
    }

    @Test
    void a_segment_size_that_is_too_small_or_not_a_multiple_of_eight_is_refused() {
        assertThatThrownBy(() -> Catalog.create(memory(), 64)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Catalog.create(memory(), 1_001)).isInstanceOf(IllegalArgumentException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void an_event_no_producer_writes_is_refused() {
        Catalog.create(memory(), SEGMENT_SIZE);
        ByteBuffer segment = memory().open("catalog-0");

        segment.putInt(FIRST_EVENT_OFFSET, 2 * SEGMENT_SIZE);
        assertThatThrownBy(() -> CatalogReader.open(memory()).read(new CollectedEvents()))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessageContaining("catalog-0");

        segment.putInt(FIRST_EVENT_OFFSET, 12);
        assertThatThrownBy(() -> CatalogReader.open(memory()).read(new CollectedEvents()))
                .isInstanceOf(UnsupportedFormatException.class);
    }

    @Test
    void an_event_of_an_unknown_kind_or_meter_type_is_refused() {
        Catalog catalog = Catalog.create(memory(), SEGMENT_SIZE);
        catalog.add(counter("orders", 0));
        ByteBuffer segment = memory().open("catalog-0");

        segment.putInt(FIRST_EVENT_OFFSET + CatalogLayout.PAYLOAD_OFFSET, 99);
        assertThatThrownBy(() -> CatalogReader.open(memory()).read(new CollectedEvents()))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("Unknown meter type 99");

        segment.putInt(FIRST_EVENT_OFFSET + CatalogLayout.KIND_OFFSET, 99);
        assertThatThrownBy(() -> CatalogReader.open(memory()).read(new CollectedEvents()))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("Unknown catalog event kind 99");
    }

    @Test
    void a_file_that_is_not_a_catalog_is_refused() {
        FileHeader.write(memory().create("catalog-0", SEGMENT_SIZE), FileKind.RINGS);

        assertThatThrownBy(() -> CatalogReader.open(memory())).isInstanceOf(UnsupportedFormatException.class);
    }

    private MemoryProvider memory() {
        return new MappedFileMemoryProvider(directory);
    }

    private static MeterDefinition counter(String name, int counterRowIndex) {
        return MeterDefinition.builder()
                .type(MeterType.COUNTER)
                .name(name)
                .counterRowIndex(counterRowIndex)
                .build();
    }

    private static MeterDefinition timer(String name) {
        return MeterDefinition.builder()
                .type(MeterType.TIMER)
                .name(name)
                .description("How long an order takes")
                .baseUnit("seconds")
                .tag("region", "日本")
                .tag("side", "buy")
                .distribution(DistributionDefinition.builder()
                        .percentiles(new double[] {0.5, 0.99})
                        .percentilePrecision(2)
                        .percentileHistogram(true)
                        .serviceLevelObjectives(new double[] {1e6, 5e6})
                        .minimumExpectedValue(1e6)
                        .maximumExpectedValue(3e10)
                        .expiry(Duration.ofMinutes(2))
                        .bufferLength(3)
                        .build())
                .build();
    }
}
