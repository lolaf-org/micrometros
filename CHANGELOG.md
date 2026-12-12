# Changelog

All notable changes to this project are recorded here, in the format of
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). This project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Each released version needs its own `## [x.y.z] - YYYY-MM-DD` heading here **before** the release is
cut: the release workflow refuses to run without one, and the GitHub Release for the tag is created
with that section as its body. Write it in the commit that precedes the release, together with the
matching `[x.y.z]:` link definition at the foot of the file.

There is deliberately no `[Unreleased]` section, which is where Keep a Changelog would collect notes
between releases. A section is written when the version it belongs to is being cut, so its heading
carries the right number and date the first time and the workflow's check has exactly one heading it
could mean.

## [0.9.0] - 2026-12-12

The first release.

### Added

- **`MicrometrosMeterRegistry`, a Micrometer registry for low-latency applications.** Its timers, distribution
  summaries and counters only write each measurement, 16 bytes, into shared memory: no lock, no allocation, no waiting,
  and no histogram in your heap. Your Micrometer code stays the same, tags, percentiles and histograms included. It
  needs Java 11, `micrometer-core` and `slf4j-api`. See [Getting started](docs/getting-started.md).
- **Gauges, time gauges, function counters, function timers and long task timers**, and so Micrometer's ready-made
  metrics, such as those of the JVM. A thread of the registry reads them once a second by default: see
  [`pollingInterval`](docs/settings.md#pollinginterval-how-often-gauges-are-read). The percentiles and histograms of
  long task timers are not exported, nor are custom meters, those made with `Meter.builder`.
- **Your application can read its own timers and distribution summaries**: their count, total, maximum and
  percentiles, as in Spring Boot's `/actuator/metrics`. The consumer computes them and writes them back every 10 seconds
  by default: see [`snapshotInterval`](docs/settings.md#snapshotinterval-reading-your-own-timers). Their histogram
  buckets are only in what the consumer exports.
- **The consumer application, `micrometros-consumer-boot`.** One per machine, it reads what every application records
  and records it into a standard Micrometer registry for each, which computes the histograms and percentiles and
  exports them. It needs Java 17, and also comes as a [container image](docs/docker.md).
- **Exporters for Prometheus and OTLP**, small jars that give the consumer Micrometer's Prometheus or OTLP registry.
  Several exporters can run at once, each for the applications you choose, and
  [any other Micrometer registry](docs/exporters.md#using-another-micrometer-registry) that exports totals can be
  plugged in.
- **The consumer as a library, `micrometros-consumer`**, to run it in your own JVM, without Spring Boot. See
  [Embedding the consumer](docs/getting-started.md#embedding-the-consumer).
- **Settings for the size of the shared memory and what happens when it fills**: the number of rings and their
  capacity, whether a full ring overwrites its oldest sample or drops the newest, and a cached clock that makes
  recording cheaper. See [Settings](docs/settings.md).
- **Losses counted, never hidden.** The consumer counts the samples lost and those too old to record, reports how far
  behind it is, and has a health check. Counters never lose anything. See [Monitoring](docs/monitoring.md).
- **Stops and crashes handled.** What an application recorded before it stopped or was killed is still exported. A
  restarted consumer takes up the applications already running. See [Operations](docs/operations.md).

[0.9.0]: https://github.com/lolaf-org/micrometros/releases/tag/v0.9.0
