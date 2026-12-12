# Exporters of the consumer application

**Your metrics are computed and exported by a standard Micrometer registry**, the same one you would otherwise put in
your application. The consumer application reads what your applications record, and records it into that registry.

You choose the registry by adding an **exporter**: a small plug-in jar that creates it and gives it its settings. **Put
the jar in the `plugins` folder, and it is on.**

| Exporter | The Micrometer registry it creates | Its jar |
|---|---|---|
| [OTLP](#otlp) | `OtlpMeterRegistry` | `micrometros-consumer-exporter-otlp.jar` |
| [Prometheus](#prometheus) | `PrometheusMeterRegistry` | `micrometros-consumer-exporter-prometheus.jar` |
| [Yours](#using-another-micrometer-registry) | any other that exports totals | |

Each application has a registry of its own, so two applications never mix their metrics.

## Setting up an exporter

In a container, see [Choosing the exporter](docker.md#choosing-the-exporter) instead.

Download the application and the exporter's jar from the
[GitHub releases](https://github.com/lolaf-org/micrometros/releases); their names end with the version, left out here.
Create a folder named `plugins` in the directory you start the application from, and put the exporter's jar in it:

```
/opt/micrometros/
├── micrometros-consumer-boot.jar
├── application.properties                      <- the settings, if you need any
└── plugins/
    └── micrometros-consumer-exporter-prometheus.jar
```

```shell
cd /opt/micrometros
java -jar micrometros-consumer-boot.jar
```

- **Take the exporter of the same version** as the application.
- **To use another folder**, set the `LOADER_PATH` environment variable: `LOADER_PATH=/somewhere/else java -jar ...`
- **Restart the application** after changing the folder: it is read at startup only.

The application logs the exporters it found when it starts:

```
Micrometros exports with prometheus the applications *
```

Settings are ordinary Spring Boot properties, and all of an exporter's start with
`micrometros.consumer.exporter.<name>.` Give them in an `application.properties` beside the jar, on the command line, or
as environment variables:

```properties
micrometros.consumer.exporter.otlp.url=http://collector:4318/v1/metrics
```

```shell
java -jar micrometros-consumer-boot.jar --micrometros.consumer.exporter.otlp.url=http://collector:4318/v1/metrics
MICROMETROS_CONSUMER_EXPORTER_OTLP_URL=http://collector:4318/v1/metrics java -jar micrometros-consumer-boot.jar
```

## Several exporters

**Each application goes to one exporter only.** With several exporters in the folder, say which applications each one
exports, with its `applications` setting:

```properties
micrometros.consumer.exporter.otlp.applications=orders,billing-*
micrometros.consumer.exporter.prometheus.applications=*-batch
```

It takes application names separated by commas, where `*` stands for any characters. By default it is `*`: every
application. Left empty, the exporter exports nothing.

| An application that matches | Goes to | In the log |
|---|---|---|
| one exporter | that one | |
| several | the first, in alphabetical order of the exporters' names | an error |
| none | nowhere: what it records is discarded | a warning |

The consumer exports [its own metrics](monitoring.md#metrics) as one more application, `micrometros-consumer`: one
exporter should match it too.

## OTLP

Creates Micrometer's `OtlpMeterRegistry` for each application. It sends the application's metrics to an OpenTelemetry
collector or any backend that accepts OTLP over HTTP.

All the settings start with `micrometros.consumer.exporter.otlp.`

| Setting | Default | What it does |
|---|---|---|
| `applications` | `*` | The [applications](#several-exporters) it exports |
| `url` | `http://localhost:4318/v1/metrics` | Where the metrics are sent |
| `step` | `1m` | How often |
| `connect-timeout` | `1s` | The longest wait for the collector to accept a connection |
| `read-timeout` | `10s` | The longest wait for its answer |
| `headers.<name>` | none | A header of each request, such as an API key |
| `resource-attributes.<name>` | none | An attribute of every application; replaces the one it gives itself |
| `compression-mode` | `none` | `none` or `gzip` |
| `batch-size` | `10000` | The most meters in a request |
| `base-time-unit` | `milliseconds` | The unit of the timers |
| `histogram-flavor` | `explicit-bucket-histogram` | Or `base2-exponential-bucket-histogram` |
| `histogram-flavor-per-meter.<prefix>` | none | The flavor of the meters whose name starts with the prefix |
| `publish-max-gauge-for-histograms` | `true` | Sends the maximum of a histogram too. That of a long task timer is always sent |
| `max-scale` | `20` | The highest scale of an exponential histogram |
| `max-bucket-count` | `160` | The most buckets of an exponential histogram |
| `max-buckets-per-meter.<prefix>` | none | The most buckets of the meters whose name starts with the prefix |

The standard `OTEL_EXPORTER_OTLP_*` environment variables change the defaults of `url`, `headers`, `compression-mode`
and `histogram-flavor`, and `OTEL_METRIC_EXPORT_INTERVAL` that of `step`. A setting given here wins over them. The
others are ignored: totals are always sent, whatever the temporality asked for, and `OTEL_SERVICE_NAME` and
`OTEL_RESOURCE_ATTRIBUTES` would describe the consumer, not your applications.

Each application is identified by its resource attributes:

- `service.name` is its application name, `service.instance.id` its instance name;
- then the attributes it gave when it created its registry;
- then your `resource-attributes`, which win over both.

## Prometheus

Creates Micrometer's `PrometheusMeterRegistry` for each application. It shows the metrics of all of them on one page,
http://localhost:8080/metrics, for Prometheus to scrape. Add it to `prometheus.yml`:

```yaml
scrape_configs:
  - job_name: micrometros
    honor_labels: true
    static_configs:
      - targets: ['localhost:8080']
```

`honor_labels: true` keeps the `instance` label of your applications. Without it, Prometheus renames theirs
`exported_instance`, and `instance` is the consumer's address for all of them.

All the settings start with `micrometros.consumer.exporter.prometheus.`

| Setting | Default | What it does |
|---|---|---|
| `applications` | `*` | The [applications](#several-exporters) it exports |
| `path` | `/metrics` | The path of the page. Its port is the application's, set by `server.port` |
| `step` | `1m` | How long a maximum or a percentile looks back: best near the scrape interval |
| `descriptions` | `true` | Sends the meters' descriptions |
| `application-label` | `application` | The label that holds the application's name |
| `instance-label` | `instance` | The label that holds its instance name |
| `attribute-labels` | none | The applications' attributes to make labels of every metric, separated by commas |
| `labels.<name>` | none | A label of every metric of every application; replaces the ones above |

An application's attributes are in the `target_info` metric rather than on each of its metrics, where a new version
would start every series again. Use `attribute-labels` for those you do want everywhere.

Good to know:

- **Give each copy of an application its own instance name.** It is the host name by default, so two copies on one
  machine have the same: only one is shown, and the consumer logs a warning.
- **An application leaves the page when it ends**, as if Prometheus scraped it itself. What it recorded after the last
  scrape is not seen: for short jobs, use OTLP, which sends the last metrics.
- **One name should be one kind of meter in all your applications.** A counter in one and a distribution summary in
  another cannot both be on the page: the application that started first wins, with a warning. A timer may have buckets
  in one application only: it is then a histogram for all, and loses its percentiles in those that publish some.

## If it does not work

| What you see | Why |
|---|---|
| `Micrometros has no exporter` | No exporter's jar was found: check that you started the application from the directory holding `plugins` |
| `Several exporters match the application` | Set the `applications` of each exporter so that only one matches, or remove a jar |
| `No exporter matches the application` | Add it to the `applications` of an exporter |
| `Micrometros has settings for an exporter` | The exporter's jar is missing, or its name is misspelled in the settings |
| `NoClassDefFoundError` | A jar that an exporter depends on is missing from `plugins` |
| `NoSuchMethodError` | `plugins` holds another version of a jar the application already contains: remove it |

## Using another Micrometer registry

To use a Micrometer registry other than those two, write its exporter: a jar with three things in it. Compile it against
`micrometros-consumer`, Spring Boot and your backend's Micrometer registry. Then put it in `plugins` with the jars it
depends on, or pack them all in one jar, except those the application already contains: Spring, SLF4J, Micrometros
itself and Micrometer's `micrometer-core`.

**1. Its settings:**

```java
@ConfigurationProperties("micrometros.consumer.exporter.acme")
public record AcmeProperties(String url) {
}
```

**2. The exporter**, a `RegistryFactory` bean, which creates the Micrometer registry. It is called once for each
application that starts, and builds the registry its metrics go to. The bean's name, here `acme`, is the exporter's: use
one lowercase word. The `micrometros.consumer.exporter.acme.applications` setting then works with nothing to write:

```java
@AutoConfiguration
@EnableConfigurationProperties(AcmeProperties.class)
public class AcmeExporter {

    @Bean
    RegistryFactory acme(AcmeProperties properties) {
        return (producer, clock) -> new AcmeMeterRegistry(properties.url(), producer.applicationName(), clock);
    }
}
```

**3. A file that names it**, `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`:

```
com.acme.AcmeExporter
```

Three rules:

- **Give the registry the clock you receive.** It follows the time at which the samples were recorded.
- **Return quickly.** You are called by the thread that reads every application's samples. Closing the registry, on the
  other hand, may take its time: it has a thread of its own.
- **Use a registry that exports totals**, as Prometheus, and OTLP by default, do. Those that export the change since the
  last time, such as Datadog's, are not supported yet.
