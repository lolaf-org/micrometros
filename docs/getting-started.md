# Getting started

By the end of this page, your application records measurements, and another JVM turns them into metrics and exports them
to Prometheus.

**You need** Linux, Java 11 for your application and Java 17 for the consumer application. The libraries are on
[Maven Central](https://central.sonatype.com/artifact/org.lolaf.micrometros/micrometros-registry), the consumer
application and its exporters in the [GitHub releases](https://github.com/lolaf-org/micrometros/releases).

## 1. See it work

The quickstart records a thousand orders and prints what Prometheus would read of them, all in one JVM. Run it from a
clone of the repository, with Java 17:

```bash
./mvnw install -DskipTests
./mvnw -q exec:java -pl micrometros-examples -Dexec.mainClass=org.lolaf.micrometros.examples.QuickstartExample
```

```
orders_latency_seconds_count{application="shop"} 1000
orders_placed_total{application="shop"} 1000.0
```

The next steps do the same with your application, and the export in a JVM of its own.

**With Spring Boot**, replace step 2 by [these instructions](spring-boot.md).

## 2. Record in your application

Add the registry, where `micrometros.version` is a property of your POM with the latest version:

```xml
<dependency>
    <groupId>org.lolaf.micrometros</groupId>
    <artifactId>micrometros-registry</artifactId>
    <version>${micrometros.version}</version>
</dependency>
```

Then create it where you create your Micrometer registry today. The rest is ordinary Micrometer code:

```java
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.lolaf.micrometros.registry.MicrometrosMeterRegistry;
import org.lolaf.micrometros.registry.MicrometrosSettings;

public class OrderGateway {

    public static void main(String[] args) throws InterruptedException {
        MeterRegistry registry = new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName("order-gateway")
                .build());
        Runtime.getRuntime().addShutdownHook(new Thread(registry::close));

        Timer latency = Timer.builder("order.latency")
                .publishPercentiles(0.5, 0.99)
                .register(registry);

        while (true) {
            long start = System.nanoTime();
            Thread.sleep(5);
            latency.record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        }
    }
}
```

When it starts, the application logs where it records:

```
Micrometros records into /dev/shm/micrometros/order-gateway-host1-4242-1797011108779
```

- **Create meters once**, and keep them in fields, as with any Micrometer registry: looking one up costs more than
  recording it.
- **Close the registry** when your application stops. If it is killed instead, the consumer still exports what it had
  recorded.
- **Every kind of meter is exported**, except custom ones, made with `Meter.builder`. Micrometer's ready-made metrics
  work too: `new JvmMemoryMetrics().bindTo(registry)`.

## 3. Export from another JVM

Download the consumer and an exporter, here Prometheus's, and start them on the same machine, with `VERSION` set to the
same version:

```bash
RELEASE=https://github.com/lolaf-org/micrometros/releases/download/v$VERSION
curl -LO $RELEASE/micrometros-consumer-boot-$VERSION.jar
curl -LO $RELEASE/micrometros-consumer-exporter-prometheus-$VERSION.jar

LOADER_PATH=micrometros-consumer-exporter-prometheus-$VERSION.jar java -jar micrometros-consumer-boot-$VERSION.jar
```

It finds your application by itself, whichever of the two started first:

```
Micrometros exports with prometheus the applications *
Micrometros consumes the applications that record in /dev/shm/micrometros
Micrometros consumes /dev/shm/micrometros/order-gateway-host1-4242-1797011108779
```

Its page has your metrics:

```bash
curl http://localhost:8080/metrics
```

```
order_latency_seconds{application="order-gateway",instance="host1",quantile="0.5"} 0.004980736
order_latency_seconds{application="order-gateway",instance="host1",quantile="0.99"} 0.00524288
order_latency_seconds_count{application="order-gateway",instance="host1"} 850
order_latency_seconds_sum{application="order-gateway",instance="host1"} 4.342677682
```

**One consumer is enough for all the applications of a machine.** To install it for good, or to export over OTLP, see
[Exporters](exporters.md); in containers, see [Containers](docker.md).

## Nothing is exported?

Open http://localhost:8080/actuator/health, and look at `applications` under `consumer`:

| What you see | Why | What to do |
|---|---|---|
| `"applications": 0` | The consumer looks in another directory than your application | Give both the same `rootDirectory`: compare the two logged when they start |
| `"applications": 0`, and `Micrometros cannot consume ...` or `cannot list the sessions ...` in the consumer's log | It may not read the application's files | Run both as the same user |
| `"applications": 1`, but nothing on `/metrics` | No exporter, or not for that application | Look for `Micrometros exports with ...` in its log, and see [Exporters](exporters.md) |
| An error on starting the application, `Micrometros cannot create its session` | It cannot write to its `rootDirectory`, or it is full | Fix the directory. Meanwhile your application runs, without metrics |

## Embedding the consumer

You do not have to use the Spring Boot application. The consumer is also a plain Java 11 library, without Spring, that
you can run in a JVM of your own, or inside your application:

| | Consumer in another JVM | Consumer in your application |
|---|---|---|
| What your recording threads do | write 16 bytes | write 16 bytes |
| Where the metrics are computed | in the other JVM | in your JVM, on the consumer's threads |
| Where the histograms and the garbage are | in the other JVM | **in your JVM** |
| Processes to run | two | one |

Embedding it partly defeats the purpose: your application allocates and uses about as much heap as with an ordinary
registry. **Processing is still fully asynchronous**: your threads never update a histogram, wait for a lock or take
part in an export.

Add the consumer:

```xml
<dependency>
    <groupId>org.lolaf.micrometros</groupId>
    <artifactId>micrometros-consumer</artifactId>
    <version>${micrometros.version}</version>
</dependency>
```

You give it a function that creates the Micrometer registry to export with, here the one of `micrometer-registry-otlp`,
a dependency to add too. Build that registry with the clock you are given, which follows the samples' times:

```java
MicrometrosConsumer consumer = new MicrometrosConsumer(
        ConsumerSettings.builder().build(),
        (identity, sampleClock) -> new OtlpMeterRegistry(OtlpConfig.DEFAULT, sampleClock),
        healthRegistry);
consumer.start();
```

`healthRegistry` receives the consumer's own metrics, such as lost samples. When your application stops, close its
registry first, then the consumer.
[`QuickstartExample`](../micrometros-examples/src/main/java/org/lolaf/micrometros/examples/QuickstartExample.java) is a
whole program.

**Inside your application, give the registry and the consumer a `rootDirectory` of their own**, such as
`/dev/shm/order-gateway`. In the default one, the consumer also reads the other applications of the machine, and another
consumer may take yours.

## Next

- [Spring Boot](spring-boot.md): recording in a Spring Boot application
- [Examples](../micrometros-examples/README.md): programs to run and to copy from
- [Settings](settings.md): yours and the consumer's, and when to change them
- [Operations](operations.md): what happens when something stops, and how to upgrade
- [Monitoring](monitoring.md): know when the consumer cannot keep up
- [Performance](performance.md): what it costs, and where
