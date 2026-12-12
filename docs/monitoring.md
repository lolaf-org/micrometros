# Monitoring the consumer application

## Health

http://localhost:8080/actuator/health says whether the consumer is running, the directory it reads, and how many
applications it reads from:

```json
"consumer": {
  "status": "UP",
  "details": { "rootDirectory": "/dev/shm/micrometros", "applications": 2 }
}
```

- **It is down when one of the consumer's threads failed.** The log says why. Nothing is read properly any more until
  you restart it.
- **It stays up when samples are lost or the consumer lags**, as a restart would only lose more. Watch the
  [metrics](#metrics) for that.
- **`"applications": 0` while applications run** means they record in another directory: theirs must be the same
  `rootDirectory`.

On Kubernetes, restarting the consumer when one of its threads failed takes a liveness probe:

```yaml
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: 8080 }
```

Give a sidecar no readiness probe: your application would receive no traffic while the consumer is not ready.

## Metrics

The consumer's own metrics are exported like those of any application, under the name `micrometros-consumer`. With
several [exporters](exporters.md#several-exporters), one of them must therefore match that name.

For each application, whose name is in the `application` tag, with its `instance`, its `pid`, and the directory of its
files in `session`:

| Metric | What it is | What to do about it |
|---|---|---|
| `micrometros.consumer.samples.lost` | Samples overwritten before they were read | Above 0, the consumer cannot keep up: give the application a larger `ringCapacity`, or the consumer more `recorders` |
| `micrometros.consumer.samples.dropped` | Samples the application did not write: two threads wrote to the shared ring at once or, with `DROP_NEWEST`, a ring was full | Give the application more [`rings`](settings.md#rings-one-for-each-thread-that-records). With `DROP_NEWEST`, it may also be the same as for lost samples |
| `micrometros.consumer.samples.expired` | Samples read later than `max-sample-age`, so not counted | The consumer was stopped or too slow for that long |
| `micrometros.consumer.lag` | How far behind the application it is, in seconds | Growing, the consumer cannot keep up |

For the consumer:

| Metric | What it is | What to do about it |
|---|---|---|
| `micrometros.consumer.sessions` | Applications being read | |
| `micrometros.consumer.reader.busy` | Seconds the reader thread spent working | Near one second per second, it cannot keep up: use more `recorders` |
| `micrometros.consumer.recorder.busy` | The same for each recorder thread, when there are several | Near one second per second, use more `recorders` |
| `micrometros.consumer.reader.blocked` | Seconds the reader thread waited for the recorder threads, when there are several | Growing, use more `recorders` |

In Prometheus, for instance, an alert on lost samples, then the share of its time the reader is busy:

```
increase(micrometros_consumer_samples_lost_total[5m]) > 0
rate(micrometros_consumer_reader_busy_seconds_total[5m])
```

The metrics Spring Boot adds (JVM, processor, web server) are exported too. To export only the ones above:

```properties
management.metrics.enable.all=false
management.metrics.enable.micrometros=true
```
