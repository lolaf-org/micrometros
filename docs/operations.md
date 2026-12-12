# Operations

What to expect when something stops, and how to upgrade. To know when it happens, see [Monitoring](monitoring.md).

## When something stops

**Your application never depends on the consumer**: whatever happens to it, the application runs on.

| What happens | Your application | Its metrics |
|---|---|---|
| Your application stops or is killed | | The consumer exports the last ones, then deletes the files |
| It is killed while no consumer runs | | They stay in shared memory. The next consumer exports them, unless the application is started again first |
| The consumer stops or is killed | Runs on | [They wait](#while-the-consumer-is-stopped) in shared memory |
| A thread of the consumer fails | Runs on | No longer exported properly: [its health](monitoring.md#health) is down. Restart it |
| Shared memory is full when your application starts | Starts, and logs an error | None, until you restart it |
| Shared memory fills up later | Runs on | Those it has go on. New meters may not be exported: an error is logged |
| Its files are deleted, [by the system](#the-files) for instance | Runs on | No longer exported until you restart it: the consumer logs an error |
| The machine restarts | | What was in shared memory is gone, and there is nothing to clean up |
| Two consumers run | Runs on | Each application's go through one of the two only, whichever finds it first. Run one per machine |

### While the consumer is stopped

- **Counters lose nothing.** When the consumer is back, it exports their whole total.
- **Gauges have the value they have when it is back**, not those they had meanwhile.
- **Timers and summaries keep their latest samples**: 4,096 for each thread that records, [by
  default](settings.md#ringcapacity-what-a-ring-can-hold). Those older than a minute are not counted, however.

When it is back, the count and the total of each timer start again from zero, as if the application had restarted.
Queries such as Prometheus's `rate()` allow for that. What your application
[reads of its own timers](settings.md#snapshotinterval-reading-your-own-timers) stops changing while the consumer is
stopped, then starts again from zero too.

## Upgrading

**Upgrade your applications and the consumer separately, in any order.** What must match is the version of the files
they share, which changes rarely; the changelog says when it does. [The file format](format.md)
describes it.

- **To upgrade the consumer**, stop it and start the new one. Upgrade its [exporters](exporters.md) with it: they must
  be of the same version.
- **When the files' version changes**, upgrade the consumer and all its applications together. An application left
  behind still runs, but is no longer exported, and the consumer's log says:

  ```
  Micrometros cannot consume /dev/shm/micrometros/order-gateway-host1-4242-1797011108779
  UnsupportedFormatException: Format version 2, this version reads 1
  ```

  If that application has ended, delete the directory: nothing else will.

## The files

Each run of an application has a directory, in the `rootDirectory`: its name, its instance, its process id and the time
it started. With the default settings, it takes about 5 MB of shared memory:

| File | What it holds | Size |
|---|---|---|
| `rings` | The samples to read | 4.3 MB, [set by](settings.md#ringcapacity-what-a-ring-can-hold) `rings` and `ringCapacity` |
| `catalog-*` | The names and tags of the meters | 0.3 MB, plus as much again each time it fills up |
| `counters-*` | The counters | 0.3 MB for every 512 |
| `polled-*` | The last values of the gauges and of [the meters read like them](settings.md#pollinginterval-how-often-gauges-are-read) | 16 KB for every 512 |
| `snapshots-*` | The last values of the timers and distribution summaries, [for your application to read](settings.md#snapshotinterval-reading-your-own-timers) | 32 KB for every 512, or for every 256 with up to 4 percentiles |
| `session` | What application it is | |
| `producer.lock`, `consumer.lock` | Who is alive | |

- **Their space is reserved when they are created**, so a full shared memory cannot crash a running application.
- **Linux may delete them when their user logs out**, even if the application still runs: systemd empties `/dev/shm` of
  the files of a user who has no session left. To prevent it, run the application as a system user, or set
  `RemoveIPC=no` in `/etc/systemd/logind.conf`.
- **The other users of the machine may be able to read them.** To prevent it, create the `rootDirectory` yourself, with
  `chmod 700`, before starting anything, and again each time the machine restarts.
