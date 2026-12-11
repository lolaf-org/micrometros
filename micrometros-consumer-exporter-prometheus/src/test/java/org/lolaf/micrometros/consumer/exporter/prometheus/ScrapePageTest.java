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
package org.lolaf.micrometros.consumer.exporter.prometheus;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import io.micrometer.core.instrument.Clock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lolaf.micrometros.consumer.RegistryFactory;
import org.lolaf.micrometros.core.session.ProducerIdentity;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

class ScrapePageTest {

    private static final String PREFIX = "--micrometros.consumer.exporter.prometheus.";

    private ConfigurableApplicationContext application;

    @AfterEach
    void tearDown() {
        application.close();
    }

    @Test
    void the_application_finds_it_under_its_name() {
        start();

        assertThat(application.getBeansOfType(RegistryFactory.class)).containsOnlyKeys("prometheus");
    }

    @Test
    void what_the_applications_record_is_scraped() throws Exception {
        start();
        record();

        HttpResponse<String> page = get("/metrics", "*/*");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.headers().firstValue("Content-Type")).get().asString()
                .startsWithIgnoringCase("text/plain").contains("version=0.0.4");
        assertThat(page.body()).contains("orders_placed_total{application=\"orders\",instance=\"host1\"} 1.0\n");
    }

    @Test
    void the_path_is_the_one_set() throws Exception {
        start(PREFIX + "path=/scrape/here");
        record();

        assertThat(get("/scrape/here", "*/*").body()).contains("orders_placed_total");
        assertThat(get("/metrics", "*/*").statusCode()).isEqualTo(404);
    }

    @Test
    void the_format_is_the_one_prometheus_asks_for() throws Exception {
        start();
        record();

        HttpResponse<String> page = get("/metrics", "application/openmetrics-text;version=1.0.0;q=0.6,"
                + "text/plain;version=0.0.4;q=0.5,*/*;q=0.1");

        assertThat(page.headers().firstValue("Content-Type")).get().asString()
                .startsWith("application/openmetrics-text");
        assertThat(page.body()).contains("orders_placed_total").endsWith("# EOF\n");
    }

    private void start(String... arguments) {
        application = new SpringApplicationBuilder(Application.class).properties("server.port=0").run(arguments);
    }

    private void record() {
        application.getBean(RegistryFactory.class)
                .create(ProducerIdentity.builder().applicationName("orders").instanceName("host1").build(),
                        Clock.SYSTEM)
                .counter("orders.placed").increment();
    }

    private HttpResponse<String> get(String path, String accept) throws IOException, InterruptedException {
        String port = application.getEnvironment().getProperty("local.server.port");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", accept)
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Configuration
    @EnableAutoConfiguration
    static class Application {
    }
}
