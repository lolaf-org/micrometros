# Performance

Micrometros against Micrometer's own Prometheus registry, with the consumer in another process, on cores of its own.
Measured on a laptop with an Intel Core Ultra 5 125U, on Linux and Java 21. Absolute figures depend on the machine:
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
of the processor times, which vary from one run to the next. Heap and allocation hardly vary.

| In the application | Kind of timer | Prometheus registry | Micrometros |
|---|---|---|---|
| Heap | basic | 1.3 MiB | **1.1 MiB** |
| | with buckets | 2.6 MiB | **1.1 MiB** |
| | with percentiles | 39.2 MiB | **1.1 MiB** |
| Allocated | basic | 98 KiB/s | **0** |
| | with buckets | 2,582 KiB/s | **0** |
| | with percentiles | 227 KiB/s | **0** |
| Processor time | basic | 31 ms/s (29 to 45) | **25 ms/s** (24 to 28) |
| | with buckets | 54 ms/s (45 to 87) | **23 ms/s** (19 to 29) |
| | with percentiles | 132 ms/s (106 to 172) | **28 ms/s** (24 to 43) |

Micrometros also takes 4.3 MiB of shared memory, outside the heap.

Timers with buckets allocate the most with Prometheus because each export writes out all of their buckets.

With Micrometros, the kind of timer makes no difference to the application, which writes the same sample for each: the
differences between its three rows are within the variation from one run to the next.

## What both JVMs pay together

Micrometros moves work from your application, the producer, to the consumer. This is the processor time of each, and
their total, against that of an application that uses the Prometheus registry and has no consumer:

| Kind of timer | Prometheus registry | Micrometros: producer | Micrometros: consumer | Micrometros: total |
|---|---|---|---|---|
| basic | 31 ms/s | 25 ms/s | 23 ms/s | **48 ms/s** |
| with buckets | 54 ms/s | 23 ms/s | 38 ms/s | **61 ms/s** |
| with percentiles | 132 ms/s | 28 ms/s | 108 ms/s | **136 ms/s** |

In total, Micrometros takes more processor time than the Prometheus registry: about the same with percentiles, where
the histograms cost the most, and up to 17 ms a second more with the cheaper timers, as the consumer has its own fixed
cost. The consumer's times vary little from one run to the next (by 1 to 5 ms/s); the Prometheus registry's vary a lot,
as the ranges above show.

The histograms move to the consumer too: with percentiles, its heap is 40 MiB.

## What a recording takes

Time of one `timer.record(...)`, by one thread, then by two threads recording the same timer:

| Kind of timer | Prometheus registry | Micrometros | with the cached clock |
|---|---|---|---|
| basic | 24 ns, then 30 | **22 ns, then 22** | **7 ns, then 7** |
| with buckets | 61 ns, then 166 | the same | the same |
| with percentiles | 128 ns, then 518 | the same | the same |

- **The kind of timer makes no difference** to Micrometros: the consumer updates the histograms. Nor do the other
  threads, as each has its ring. (Measured for all three with the cached clock, for the first with both.)
- **Two thirds of it is reading the clock**, to give each sample its time. The `cachedClock` setting has a thread read
  it every 10 ms instead. It is off by default; the durations you record are exact either way.
- A counter takes 4 ns, against 9.

## How much the consumer can read

The samples a second that a consumer feeding a Prometheus registry can process, from 1,000 timers, before it loses any:

| Kind of timer | 1 recorder, the default | 2 recorders | 4 recorders |
|---|---|---|---|
| basic | over 16 million | over 16 million | over 16 million |
| with buckets | about 11 million | over 16 million | over 16 million |
| with percentiles | about 2 million | about 4.5 million | about 8.5 million |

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
