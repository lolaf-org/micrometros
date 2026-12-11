# Micrometros examples

Runnable programs, smallest first. Build once from the repository root, then run any example from there:

```bash
./mvnw install -DskipTests
./mvnw -q exec:java -pl micrometros-examples -Dexec.mainClass=org.lolaf.micrometros.examples.QuickstartExample
```

They print what they show. Set `org.slf4j.simpleLogger.defaultLogLevel=info` in
[`simplelogger.properties`](src/main/resources/simplelogger.properties) to watch Micrometros at work beside it.

They all record through [`Orders`](src/main/java/org/lolaf/micrometros/examples/Orders.java) or a meter of their own:
ordinary Micrometer code, which does not know that its registry is Micrometros.

## `QuickstartExample`: start here

An application and its consumer in one JVM. The application's thread only writes samples; the consumer's thread
reads them into a Prometheus registry, which the example prints.
[`QuickstartExample`](src/main/java/org/lolaf/micrometros/examples/QuickstartExample.java) has the whole of the wiring.

```
orders_latency_seconds_bucket{application="shop",le="0.005"} 259
orders_latency_seconds_bucket{application="shop",le="0.01"} 522
orders_latency_seconds_bucket{application="shop",le="+Inf"} 1000
orders_latency_seconds_count{application="shop"} 1000
orders_placed_total{application="shop"} 1000.0
```

## `ApplicationExample` and `ConsumerExample`: two processes

The application records and knows nothing of histograms or Prometheus: the consumer, in a JVM of its own, does that
work. Run each in its own terminal, in any order, and stop either with Ctrl+C:

```bash
./mvnw -q exec:java -pl micrometros-examples -Dexec.mainClass=org.lolaf.micrometros.examples.ApplicationExample
./mvnw -q exec:java -pl micrometros-examples -Dexec.mainClass=org.lolaf.micrometros.examples.ConsumerExample
```

**Both must use the same root directory**, or the consumer never finds the application and nothing says so. Here it is
the default one of both; give another as `-Dexec.args=/some/directory`, to both.

### With the consumer application

Writing your own consumer is optional. The Spring Boot one does the same with no code: stop `ConsumerExample`, leave
`ApplicationExample` running, and start it with the Prometheus exporter.

```bash
LOADER_PATH=$(ls micrometros-consumer-exporter-prometheus/target/micrometros-consumer-exporter-prometheus-*[0-9T].jar) \
  java -jar micrometros-consumer-boot/target/micrometros-consumer-boot-*[0-9T].jar
curl http://localhost:8080/metrics
```

```
orders_placed_total{application="shop",instance="host1"} 1975.0
```

See [its exporters](../docs/exporters.md) and [its container image](../docs/docker.md).

## `FullRingExample`: when the consumer cannot keep up

Each recording thread writes to a ring of fixed size, and recording never waits. What becomes of the samples when the
ring is full is the `fullRingPolicy` setting. Here the consumer starts only after 3000 samples were recorded:

```
3000 samples, numbered from 1, in a ring of 1024
OVERWRITE_OLDEST  exported 1023, the last being number 3000; lost 1977, dropped 0
DROP_NEWEST       exported 1024, the last being number 1024; lost 0, dropped 1976
```

The consumer reports both counts, to [watch in production](../docs/monitoring.md). Counters never lose anything:
they do not go through the rings.
