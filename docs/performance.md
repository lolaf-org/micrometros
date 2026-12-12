# Performance

Micrometros against Micrometer's own Prometheus registry, with the consumer in another process, on cores of its own.
Measured on a 5 GHz processor, on Linux and Java 21. Absolute figures depend on the machine:
compare the columns, then [measure on yours](#measuring-on-yours).

## What is measured

What a timer costs depends on what you ask Micrometer to publish for it. Each measurement is made with three kinds of
timers, from the cheapest to the costliest:

| Kind of timer | How it is declared | What the registry keeps and exports |
|---|---|---|
| **Basic** | `Timer.builder("orders")` | The count, the total and the maximum. **No histogram** |
| **With buckets** | the same, with `.publishPercentileHistogram()` | Also **a histogram, exported as it is**: how many recordings fell in each bucket, such as 1 to 2 ms. Prometheus can compute percentiles from it, but the registry does not |
| **With percentiles** | the same, with `.publishPercentiles(0.5, 0.95, 0.99, 0.999)` | Also **a finer histogram, kept in memory only**: the registry computes the percentiles from it, and exports them without the histogram |

A timer with percentiles is the costliest because of its histogram, which is much larger, and which each recording
updates several times over.

## What an application pays

1,000 timers of one kind, recorded 200,000 times a second by 4 threads and exported every 15 seconds. The application
alone, with no metrics, takes 0.7 MiB of heap and 15 ms of processor time a second: both are included. 10 ms of
processor time a second is 1% of a core.

Each case was measured five times, for a minute after a minute of warm-up. The tables give the median, and the range
of the processor times. Heap and allocation hardly vary.

| In the application | Kind of timer | Prometheus registry | Micrometros |
|---|---|---|---|
| Heap | basic | 1.2 MiB | **0.8 MiB** |
| | with buckets | 2.6 MiB | **0.8 MiB** |
| | with percentiles | 39.2 MiB | **0.8 MiB** |
| Allocated | basic | 97 KiB/s | **0** |
| | with buckets | 2,583 KiB/s | **0** |
| | with percentiles | 242 KiB/s | **0** |
| Processor time | basic | 20 ms/s (19 to 21) | **17 ms/s** (17 to 17) |
| | with buckets | 28 ms/s (27 to 28) | **17 ms/s** (17 to 18) |
| | with percentiles | 50 ms/s (49 to 51) | **17 ms/s** (17 to 17) |

**Without the application's own 15 ms**, the metrics take 2 ms a second with Micrometros, whatever the kind of timer,
against 5, 12 and 34 with the Prometheus registry.

Micrometros also takes 4.3 MiB of shared memory, outside the heap.

Timers with buckets allocate the most with Prometheus because each export writes out all of their buckets.

With Micrometros, the kind of timer makes no difference to the application, which writes the same sample for each.

## What both JVMs pay together

Micrometros moves work from your application, the producer, to the consumer. This is the processor time of each, and
their total, against that of an application that uses the Prometheus registry and has no consumer:

| Kind of timer | Prometheus registry | Micrometros: producer | Micrometros: consumer | Micrometros: total |
|---|---|---|---|---|
| basic | 20 ms/s | 17 ms/s | 16 ms/s | **33 ms/s** |
| with buckets | 28 ms/s | 17 ms/s | 23 ms/s | **40 ms/s** |
| with percentiles | 50 ms/s | 17 ms/s | 48 ms/s | **65 ms/s** |

**In total, Micrometros takes more processor time than the Prometheus registry**: 13 to 15 ms a second more, for the
consumer's own fixed cost and for reading the samples. What you gain is where this time is spent: not in your
application.

The histograms move to the consumer too: with percentiles, its heap is 40 MiB.

These figures were measured before the consumer wrote the timers' values back for [your application to
read](settings.md#snapshotinterval-reading-your-own-timers), which takes it 1 to 2 ms a second more with percentiles,
at the default interval.

## What a recording takes

Time of one `timer.record(...)`, by one thread, then by two threads recording the same timer:

| Kind of timer | Prometheus registry | Micrometros | with the cached clock |
|---|---|---|---|
| basic | 22 ns, then 23 | **21 ns, then 21** | **7 ns, then 7** |
| with buckets | 41 ns, then 93 | **21 ns, then 21** | **7 ns, then 7** |
| with percentiles | 66 ns, then 240 | **21 ns, then 21** | **7 ns, then 7** |

- **Neither the kind of timer nor the other threads make a difference** to Micrometros: the consumer updates the
  histograms, and each thread has its ring.
- **Two thirds of it is reading the clock**, to give each sample its time. The `cachedClock` setting has a thread read
  it every 10 ms instead. It is off by default; the durations you record are exact either way.
- **Counters are no faster**: 4 ns, against 3 with the Prometheus registry.
- **No recording allocates**, with either registry.

## How much the consumer can read

The samples a second that a consumer feeding a Prometheus registry can process, from 1,000 timers, before it loses any:

| Kind of timer | 1 recorder, the default | 2 recorders | 4 recorders |
|---|---|---|---|
| basic | over 16 million | over 16 million | over 16 million |
| with buckets | over 16 million | over 16 million | over 16 million |
| with percentiles | over 6 million | about 15 million | over 16 million |

16 million is the most we sent, from 4 threads.

Raise its `recorders` setting beyond that. [Its metrics](monitoring.md#metrics) tell when.

## When samples are lost

A ring holds 4,096 samples of its thread, and the consumer looks at it every 2 ms. Measured with a consumer that keeps
up:

- **Once running, none were lost** up to a million samples a second per thread, the most we tried.
- **At start-up, some can be**: the consumer takes up to 100 ms to find a new application, and half a second if a
  thousand timers have percentiles. A thread that records more than a ring holds before then overwrites its first
  samples.
- **Above 64 threads that record**, the others share one ring, and lose a sample whenever two write at once: raise the
  `rings` setting to your number of threads.

The consumer [counts](monitoring.md#metrics) every one of them.

## Measuring on yours

```bash
./mvnw package -DskipTests
BENCHMARK_CPUS=0-2 BENCHMARK_CONSUMER_CPUS=3-5 micrometros-benchmarks/run.sh
```

The first variable is the processors your application runs on, the second the consumer's: give each fast cores of its
own, which `lscpu -e` lists. It takes a little over two hours and needs Linux. Each benchmark writes its results to
`micrometros-benchmarks/results/jmh-result-<benchmark>-<date>.json`.
