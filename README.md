# Micrometros

[![build](https://github.com/lolaf-org/micrometros/actions/workflows/build.yml/badge.svg)](https://github.com/lolaf-org/micrometros/actions/workflows/build.yml)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=lolaf-org_micrometros&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=lolaf-org_micrometros)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE.txt)
[![Documentation](https://img.shields.io/badge/docs-micrometros.lolaf.org-blue.svg)](https://micrometros.lolaf.org/)

**An asynchronous Micrometer registry for low-latency Java applications.** Your application only records its measurements; another JVM
computes the metrics, stores them and exports them.

With an ordinary [Micrometer](https://micrometer.io) registry, the thread that calls `timer.record(...)` also updates
the timer's histogram, and your application holds all the histograms in its heap. Each export then allocates objects
that your garbage collector has to clean up.

With Micrometros, `timer.record(...)` only writes the measurement, 16 bytes, into shared memory. A second JVM, the
consumer, reads it and records it into the Micrometer registry you would otherwise have put in your application.

This is what it changes for an application with 1,000 timers that publish percentiles, the costliest kind, recorded
200,000 times a second:

| In your application | Micrometer's Prometheus registry | Micrometros |
|---|---|---|
| Memory allocated by the metrics | 242 KiB per second | **none** |
| Heap used | 39 MiB | **1 MiB** |
| Processor time | 50 ms per second | **17 ms per second** |

Without metrics, the application takes 15 ms of processor time a second. [Performance](docs/performance.md) has all
the measurements: the other kinds of timers, and what the consumer uses.

## What you get

- **Your Micrometer code, unchanged**: only the registry you create is different. Timers, distribution summaries,
  counters, gauges and the others work as usual, with their tags, percentiles and histograms. So do Micrometer's
  ready-made metrics, such as those of the JVM.
- **Recording without locks, allocation or waiting**: your threads never wait for each other or for the consumer. If the
  consumer is slow or stopped, your application runs on as if nothing happened.
- **No histograms in your heap**: they are in the consumer's. Your application uses about 5 MB of shared memory, a size
  [you can configure](docs/settings.md).
- **Asynchronous processing**: the consumer computes and exports the metrics on its own threads.
- **The Micrometer registry of your choice**: the consumer feeds a standard Micrometer registry, the same one you would
  otherwise put in your application. Micrometer's Prometheus and OTLP registries come ready to use, and
  [you can plug in another](docs/exporters.md).
- **A consumer ready to run**: a Spring Boot application, also as a [container image](docs/docker.md). One consumer
  serves all the applications of a machine. You can also
  [embed it in your application](docs/getting-started.md#embedding-the-consumer), without Spring Boot.
- **Crashes handled**: if your application is killed, the consumer still exports what it had recorded. If the consumer
  is killed, restart it and it resumes reading your running applications.
- **No hidden losses**: the consumer [counts every lost sample](docs/monitoring.md) and reports how far behind it is.
- **Few dependencies**: the registry needs Java 11, `micrometer-core` and `slf4j-api`, nothing else.

## Why Micrometros

The code you most need to measure is the code where latency matters most, so that is also where your metrics run.

You can spend months tuning a low-latency application: lock-free structures, hot paths that do not allocate, threads
pinned to cores, GC pauses tracked down one by one. Then you add a timer to each hot path, and:

- every recording updates a histogram on the thread you tuned, competing with the other threads that record the same
  timer,
- every timer keeps its histograms in the heap you worked to keep small,
- every export reads all those histograms and allocates objects to do it.

**Your application no longer allocates, but its metrics do.** The usual remedy is to measure less: fewer timers, no
percentiles, or no metrics at all on the hot path.

**With Micrometros, you can time every hot path, with percentiles.** Recording into a timer with
percentiles takes your thread no longer than into a plain one, because the consumer computes them. The histograms fill
the heap of another JVM, and its garbage collector cleans up after them, without pausing your application.

If your application is not sensitive to latency, choose one of Micrometer's own registries: they are simpler to run.

## How it works

```
      Your application's JVM                                     The consumer's JVM
┌────────────────────────────────┐                     ┌──────────────────────────────────┐
│  timer.record(...)             │    shared memory    │  a standard Micrometer registry: │
│                                │                     │  histograms, percentiles,        │
│  no histogram, no allocation,  │ ──────────────────> │  export to Prometheus or OTLP    │
│  no lock, no export            │      16 bytes       │                                  │
└────────────────────────────────┘                     └──────────────────────────────────┘
```

- **The producer** is the Micrometros registry, in your application. Each recording thread has its own ring buffer in
  shared memory, and writes its measurements there.
- **The consumer** reads the ring buffers and records the measurements into a standard Micrometer registry, such as
  Micrometer's `PrometheusMeterRegistry`. That registry computes the histograms and percentiles and exports them. The
  consumer normally runs in a JVM of its own, on the same machine.

## What it costs

- **The work is moved, not removed.** The two JVMs together use [more processor
  time](docs/performance.md#what-both-jvms-pay-together) than Micrometer's Prometheus registry alone: 65 ms a second
  instead of 50 in the example above.
- **Samples can be lost.** Recording never waits, so if the consumer falls too far behind, either the oldest or the
  newest samples are dropped, [as you configure](docs/settings.md#fullringpolicy-which-samples-to-lose): the oldest by
  default. The consumer counts them. Counters never lose anything.
- **Only Micrometer registries that export totals can be used**, such as Prometheus's, and OTLP's by default. Those that
  export the change since the last time, such as Datadog's, cannot.
- **Both JVMs run on the same machine**, since they share memory. Micrometros is tested on Linux x86.
- **Your application reads its own timers and distribution summaries with a delay**: the consumer computes their values
  and writes them back every 10 seconds [by default](docs/settings.md#snapshotinterval-reading-your-own-timers).
- **Gauges are read by a thread in your application**, as only it can, once a second [by
  default](docs/settings.md#pollinginterval-how-often-gauges-are-read). Function counters, function timers and long task
  timers too.
- **Two things are not exported**: the percentiles and histograms of long task timers, and custom meters, those made
  with `Meter.builder`.

## Getting started

Micrometros is available on [Maven Central](https://central.sonatype.com/artifact/org.lolaf.micrometros/micrometros-registry).

- [Getting started](docs/getting-started.md) takes you step by step to your first metrics in Prometheus.
- [The examples](micrometros-examples/README.md) are complete programs to run and to copy from.

## Documentation

Also published at [micrometros.lolaf.org](https://micrometros.lolaf.org/).

- [Getting started](docs/getting-started.md): from the Maven dependency to your first metrics in Prometheus
- [Spring Boot](docs/spring-boot.md): recording in a Spring Boot application
- [Performance](docs/performance.md): the measurements, and how they were made
- [Exporters](docs/exporters.md): choosing the Micrometer registry that exports your metrics
- [Containers](docs/docker.md): running the consumer with Docker or Kubernetes
- [Settings](docs/settings.md): your application's and the consumer's, and when to change them
- [Operations](docs/operations.md): what happens when something stops, and how to upgrade
- [Monitoring](docs/monitoring.md): the consumer's health and its own metrics
- [Examples](micrometros-examples/README.md): complete programs to run
- [The file format](docs/format.md): what is in the shared memory, for those who change Micrometros

## Support

Support is community only, on a best-effort basis: [issues](https://github.com/lolaf-org/micrometros/issues) are read and
answered, with no guaranteed response time. To contribute, see [CONTRIBUTING.md](CONTRIBUTING.md); to report a security
problem, see [SECURITY.md](SECURITY.md).

## Licence

Apache License 2.0.

Not affiliated with or endorsed by the Micrometer project or Broadcom.
