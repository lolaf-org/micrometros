# Micrometros

> A Micrometer registry for low-latency Java applications, whose metrics are computed and exported by another JVM.

With Micrometros, `timer.record(...)` writes 16 bytes into shared memory and allocates nothing. A second JVM on the same
Linux machine, the consumer, reads them, records them into a standard Micrometer registry and exports them, to
Prometheus or over OTLP. The application keeps no histogram in its heap and never waits for the consumer.

- Maven Central, groupId `org.lolaf.micrometros`; an application needs `micrometros-registry`, on Java 11 and up.
- The consumer is an executable jar on Java 17 and up, or the Docker image `ghcr.io/lolaf-org/micrometros-consumer`.
- Source: https://github.com/lolaf-org/micrometros, Apache License 2.0.

## Docs

- [Overview](index.md): what Micrometros is, what it changes for an application and its limits
- [Getting started](getting-started.md): How do I record my first metrics, run the consumer and see them in Prometheus?
- [Spring Boot](spring-boot.md): How do I record in a Spring Boot application, without its own exporters recording too?
- [Performance](performance.md): What does it cost my application and the consumer, and how many samples a second can be read?
- [Exporters](exporters.md): How do I export to Prometheus or over OTLP, choose which applications each exporter takes, or write my own?
- [Containers](docker.md): How do I run the consumer with Docker or Kubernetes, and share the memory with my application?
- [Settings](settings.md): What does each setting of my application and of the consumer decide, and when do I change it?
- [Operations](operations.md): What happens to my application and its metrics when something stops, and how do I upgrade?
- [Monitoring](monitoring.md): How do I know that the consumer is healthy, and that it reads fast enough to lose no sample?
- [The file format](format.md): What exactly is in the shared memory, for a change to Micrometros or another reader?
