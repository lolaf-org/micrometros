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
package org.lolaf.micrometros.consumer.exporter.prometheus.scrape;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Supplier;

import io.prometheus.metrics.expositionformats.ExpositionFormatWriter;
import io.prometheus.metrics.expositionformats.ExpositionFormats;
import io.prometheus.metrics.model.snapshots.MetricSnapshots;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Answers Prometheus in the format it asks for.
 */
public final class ScrapeHandler implements HandlerFunction<ServerResponse> {

    private final Supplier<MetricSnapshots> metrics;
    private final ExpositionFormats formats;

    public ScrapeHandler(Supplier<MetricSnapshots> metrics) {
        this.metrics = metrics;
        this.formats = ExpositionFormats.init();
    }

    @Override
    public ServerResponse handle(ServerRequest request) throws IOException {
        ExpositionFormatWriter writer = formats.findWriter(request.headers().firstHeader(HttpHeaders.ACCEPT));
        ByteArrayOutputStream page = new ByteArrayOutputStream();
        writer.write(page, metrics.get());
        return ServerResponse.ok()
                .contentType(MediaType.parseMediaType(writer.getContentType()))
                .body(page.toByteArray());
    }
}
