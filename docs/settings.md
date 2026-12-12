# Settings

The defaults suit most applications. Two things are worth checking against yours:

- **More than 64 threads record?** Raise [`rings`](#rings-one-for-each-thread-that-records).
- **The consumer counts [lost samples](monitoring.md#metrics)?** Raise
  [`ringCapacity`](#ringcapacity-what-a-ring-can-hold), or [`recorders`](#recorders-when-one-thread-is-not-enough) if it
  is busy all the time.

## Your application's

Given to `MicrometrosSettings.builder()`:

| Setting | Default | What it does |
|---|---|---|
| `applicationName` | none: required | The name your metrics are exported with |
| `instanceName` | the host name | Tells two copies of the application apart: change it when both run on one machine |
| `attributes` | none | Descriptions exported with the metrics, such as a version or an environment |
| `rootDirectory` | `/dev/shm/micrometros` | Where the samples are written. **The same as the consumer's**, and in memory |
| `rings` | 64 | [The threads that can record without sharing a ring](#rings-one-for-each-thread-that-records) |
| `ringCapacity` | 4096 | [The samples each ring holds](#ringcapacity-what-a-ring-can-hold), a power of two |
| `fullRingPolicy` | `OVERWRITE_OLDEST` | [Which samples are lost](#fullringpolicy-which-samples-to-lose) when a ring is full |
| `cachedClock` | `false` | [Faster recording](#cachedclock-recording-faster), with less precise sample times |
| `cachedClockPrecision` | 10 ms | How late a sample's time can be with the cached clock |
| `pollingInterval` | 1 s | [How often gauges are read](#pollinginterval-how-often-gauges-are-read), and the other meters like them |
| `snapshotInterval` | 10 s | [How often your application gets the values of its own timers](#snapshotinterval-reading-your-own-timers) |

`rootDirectory` is the system's temporary directory, plus `micrometros`, on a machine without `/dev/shm`.

### `rings`: one for each thread that records

A thread takes a ring at its first recording and keeps it until it ends. The threads beyond the last ring share one
more, which is slower and loses a sample whenever two threads write at once. The application then logs a warning:

```
The 64 rings of Micrometros are all owned by running threads
```

Set it to the number of threads that record, including those that record only now and then.

### `ringCapacity`: what a ring can hold

A ring must hold what its thread records while the consumer is not reading it. That is 2 ms at a time normally, and more
when the consumer's JVM pauses for its garbage collector. This is how long each capacity lasts:

| `ringCapacity` | Memory, with 64 rings | 10,000 samples/s per thread | 100,000 | 1,000,000 |
|---|---|---|---|---|
| 1024 | 1 MB | 100 ms | 10 ms | 1 ms: too short |
| 2048 | 2 MB | 205 ms | 20 ms | 2 ms: too short |
| **4096** | **4 MB** | **410 ms** | **41 ms** | **4 ms** |
| 16384 | 17 MB | 1.6 s | 164 ms | 16 ms |
| 65536 | 68 MB | 6.6 s | 655 ms | 66 ms |

The memory is `(rings + 1) × ringCapacity × 16` bytes, plus about 0.5 MB for the rest.

**A larger ring absorbs bursts and pauses, not a consumer that is always too slow**: for that, see
[`recorders`](#recorders-when-one-thread-is-not-enough).

### `fullRingPolicy`: which samples to lose

When a ring is full, recording never waits, so a sample has to go:

- **`OVERWRITE_OLDEST`**, the default, replaces the oldest. You keep the most recent measurements.
- **`DROP_NEWEST`** does not write the new one. You keep those made before the consumer fell behind.

Either way the consumer [counts them](monitoring.md#metrics). Counters do not go through the rings and lose nothing.

### `cachedClock`: recording faster

Each sample carries the time it was recorded. Reading it is most of what a recording costs, so with `cachedClock` a
thread of the registry reads it once every `cachedClockPrecision` for all the others. [Recording is then three times
faster](performance.md#what-a-recording-takes).

- **You lose** precision on *when* a sample was recorded, up to 10 ms. **The durations you record stay exact.**
- **You pay** one more thread in your application, which wakes up 100 times a second by default.

### `pollingInterval`: how often gauges are read

A gauge's value comes from a function of your application, which the consumer cannot call. A thread of the registry,
`micrometros-poller`, calls it at this interval, and the consumer exports the last value read. The same goes for time
gauges, function counters, function timers and long task timers. Without any of these, the thread does not exist.

- **Keep it well below the time between two exports.** A value is exported up to one interval late, which distorts the
  rates computed from a function counter when the two are close.
- **Your functions should return quickly.** One that blocks delays the other meters of this kind, but never the threads
  that record.
- **The functions may allocate**, as do several of those Micrometer and Spring Boot provide. A longer interval makes
  less garbage: see [Spring Boot's gauges](spring-boot.md#spring-boots-gauges).
- **A function that fails** is logged once. A counter or a timer then keeps its last value, and a gauge becomes `NaN`,
  as Micrometer's do.

Long task timers are exported with their active tasks, the total duration of these and the longest one, without
percentiles or a histogram: if you ask for them, the application logs a warning.

### `snapshotInterval`: reading your own timers

The consumer computes the statistics of your timers and distribution summaries. At this interval, it also writes them
back to shared memory, where your application reads them: `count()`, `totalTime()`, `max()`, `takeSnapshot()`, or Spring
Boot's `/actuator/metrics`.

- **They are up to one interval old**: a `count()` right after a `record()` does not include it yet.
- **They come from the consumer.** Without one they are zero, and when it stops they keep their last values. When it
  starts again, the count and the total start again from zero, as in what it exports.
- **They are those its Micrometer registry computes**, the percentiles you asked for included. Only the histogram is
  missing: `histogramCounts()` is empty.
- **The consumer does the work**, on a thread of its own: about 15 ms of processor time each time for 1,000 timers with
  percentiles, far less without. Your threads do nothing for it. Each timer takes 64 bytes of shared memory, 128 with
  up to 4 percentiles.

`Duration.ZERO` turns it off, if your application never reads its timers.

## The consumer's

For the consumer application these are Spring Boot properties, all starting with `micrometros.consumer.`, given [like
those of an exporter](exporters.md#setting-up-an-exporter). As a library, give them to `ConsumerSettings.builder()`,
under the same names in camel case, except the idle strategy: `idleStrategy(BackoffIdleStrategy::new)`.

| Setting | Default | What it does |
|---|---|---|
| `root-directory` | `/dev/shm/micrometros` | Where the applications write. **The same as theirs** |
| `recorders` | 1 | [The threads that compute the metrics](#recorders-when-one-thread-is-not-enough) |
| `dispatch-ring-capacity` | 16384 | What can wait for each recorder, a power of two. Only used with several |
| `idle-strategy.type` | `fixed` | [How it waits](#idle-strategy-how-often-it-reads) when there is nothing to read |
| `session-discovery-interval` | 100 ms | How often it looks for new applications |
| `max-sample-age` | 1 min | A sample read later than that is not counted |

The exporters have [their own settings](exporters.md).

### `recorders`: when one thread is not enough

By default, one thread reads the samples and computes the metrics. On [our
machine](performance.md#how-much-the-consumer-can-read), it can process over 6 million samples a second from timers with
percentiles, and over 16 million from the others. A slower processor handles fewer.

Above that, or when `micrometros.consumer.reader.busy` nears one second per second, use 2 recorders or more:
[each one adds about as much](performance.md#how-much-the-consumer-can-read). They need free cores. If
`micrometros.consumer.reader.blocked` then grows, add another; if only during bursts, raise `dispatch-ring-capacity`.

### `idle-strategy`: how often it reads

| `idle-strategy.type` | When it has nothing to read |
|---|---|
| `fixed` | It sleeps `idle-strategy.fixed.park`, 2 ms by default |
| `backoff` | It tries again at once, then sleeps longer and longer: from 50 µs to 1 ms by default |

- **`fixed`** is right for nearly everyone. A shorter `park` makes smaller rings sufficient, for more processor time.
- **`backoff`** hardly sleeps while samples keep coming: it can use most of a core for each thread of the consumer. It
  takes `idle-strategy.backoff.max-spins`, `max-yields`, `min-park` and `max-park`.

### `session-discovery-interval` and `max-sample-age`

- **A busy application can lose samples when it starts**, if it fills a ring before the consumer finds it. Searching
  more often shortens that, at the price of a little garbage in the consumer.
- **Metrics backends have no past**: a sample is counted when it is read, not when it was recorded. `max-sample-age`
  keeps a consumer that was stopped from counting old samples as new. They are then counted as `expired`.
