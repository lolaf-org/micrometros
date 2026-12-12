# In a Spring Boot application

Your application records with Micrometros instead of exporting its metrics itself: one dependency, one bean and one
property. The consumer is the same as for any other application: see [Getting
started](getting-started.md#3-export-from-another-jvm).

## Set it up

**1. Add the registry** to an application that already has `spring-boot-starter-actuator`:

```xml
<dependency>
    <groupId>org.lolaf.micrometros</groupId>
    <artifactId>micrometros-registry</artifactId>
    <version>${micrometros.version}</version>
</dependency>
```

Keep the version of Micrometer that Spring Boot chooses: any from 1.10 works.

**2. Declare it as a bean.** Spring Boot then uses it everywhere, and closes it when the application stops:

```java
@Configuration
public class MetricsConfiguration {

    @Bean
    MicrometrosMeterRegistry micrometrosMeterRegistry(@Value("${spring.application.name}") String applicationName) {
        return new MicrometrosMeterRegistry(MicrometrosSettings.builder()
                .applicationName(applicationName)
                .build());
    }
}
```

**3. Turn off Spring Boot's own exports**, in `application.properties`:

```properties
management.defaults.metrics.export.enabled=false
```

**Do not skip this one** if your application has a registry such as `micrometer-registry-prometheus` among its
dependencies. Spring Boot would record every measurement into both, and the histograms would be back in your heap, on
your threads. Better still, remove that dependency.

## What stays the same

- **Your code**: inject `MeterRegistry`, use `@Timed` or the Observation API as before.
- **The metrics Spring Boot adds**: HTTP requests, JVM, Tomcat, connection pools, logs.
- **The `management.metrics.*` properties**: common tags, meters turned off, percentiles, histograms. Your
  `MeterFilter` and `MeterRegistryCustomizer` beans apply too.

```properties
management.metrics.tags.region=eu
management.metrics.distribution.percentiles.http.server.requests=0.5,0.99
```

## What changes

- **`/actuator/prometheus` is gone.** Your metrics are on the [consumer's page](exporters.md#prometheus), or sent by it
  over OTLP.
- **`/actuator/metrics` shows timers and distribution summaries with a delay**: the consumer computes their values and
  writes them back [every 10 seconds](settings.md#snapshotinterval-reading-your-own-timers). They are zero if no
  consumer runs. Counters and gauges are always current.

## Spring Boot's gauges

Spring Boot registers many gauges and function counters: a small web application has about 85. Only your application
can read them, so a thread of the registry does, [once a
second](settings.md#pollinginterval-how-often-gauges-are-read). In that small application, with Spring Boot 4.2, it
takes about 1 ms of processor time and **allocates about 65 KB each second**. Your threads do nothing for it, but the
garbage ends up in your heap.

This is nothing for most applications. If you tuned yours not to allocate, read them less often:

```java
.pollingInterval(Duration.ofSeconds(10))
```

That is ten times less garbage, for values up to 10 seconds old: keep it below the time between two exports. You can
also turn off the meters you do not need. One alone, the number of threads in each state, makes half of that garbage:

```properties
management.metrics.enable.jvm.threads.states=false
```
