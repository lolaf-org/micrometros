# The file format

What applications and the consumer write to each other in shared memory, in **version 1**. You do not need it to use
Micrometros: it is for those who change it, or read the files with something else. For what the files are and how much
space they take, see [Operations](operations.md#the-files).

**The only number that must match between an application and its consumer is the format version**, not the version of
their jars. The consumer refuses any other.

## The directory of a session

A session is one run of an application. Its directory, in the `rootDirectory`, is named
`<application>-<instance>-<pid>-<start time>`, where `_` replaces the characters unsafe in a file name. `-2`, `-3` and
so on are added if it exists already.

| File | Created | Written by |
|---|---|---|
| `producer.lock` | first, already locked | nobody: the application holds its lock for life |
| `rings` | at the start | the application, except the read positions |
| `catalog-0`, `catalog-1`... | the first at the start, the others when the last is full | the application |
| `counters-0`, `counters-1`... | with the first counter, then when the last is full | the application |
| `polled-0`, `polled-1`... | with the first polled meter, then when the last is full | the application |
| `snapshots-0`, `snapshots-1`... | with the first timer or distribution summary, then when the last is full. Never if the snapshot interval is 0 | the consumer |
| `session` | last | the application |
| `consumer.lock` | by the consumer | nobody: the consumer holds its lock while it reads the session |

- **The session exists once the state in `session` is not zero.** Until then, a reader ignores the directory.
- **A free `producer.lock` means that the application is gone**, however it ended: the system releases the lock.
- **The consumer deletes the directory** of an application that is gone, once it has read everything. An application
  that starts deletes the sessions its previous runs left, if it can take both locks.
- **`session` is deleted first**, so that a directory being deleted looks like one being created.

## Rules for every file

- **Numbers** are in the byte order of the machine. `int` and `float64` are 4 and 8 bytes, `long` is 8.
- **Files never change size.** They are filled with zeros when created.
- **A cache line** is 64 bytes.

Each file starts with a header of one cache line:

| Offset | Type | Content |
|---|---|---|
| 0 | int | `0x4D4D5453`. Read reversed, the file comes from a machine of the other byte order |
| 4 | int | The format version: 1 |
| 8 | int | The kind of file: 1 `rings`, 2 `counters`, 3 `session`, 4 `catalog`, 5 `polled`, 6 `snapshots` |

Two files hold **payloads**: values one after the other, without alignment.

| Value | Written as |
|---|---|
| string | int length in bytes, or -1 if absent, then UTF-8 |
| list of float64 | int count, or -1 if absent, then the numbers |
| map of strings | int count, then each key and its value, as strings |
| boolean | int, 0 or 1 |
| optional value | int, -1 if absent, or 1 followed by the value |

## `session`

| Offset | Type | Content |
|---|---|---|
| 64 | int | The state: 0 being written, 1 open, 2 closed by the application |
| 68 | int | The full-ring policy: 1 `OVERWRITE_OLDEST`, 2 `DROP_NEWEST` |
| 72 | long | The start time, in milliseconds since 1970: the origin of the samples' times |
| 80 | long | The process id |
| 88 | int | The number of rings, the shared one included |
| 92 | int | The capacity of a ring, in samples: a power of two, 4 or more |
| 96 | long | The snapshot interval, in nanoseconds: 0 if the application wants no snapshots |
| 104 | int | The length of the payload |
| 108 | payload | The application's name (string), its instance's (string), its attributes (map) |

The state is written last, with release semantics, and read with acquire.

## `rings`

After the header, one ring after the other. The last is the one shared by the threads that have none of their own. At
the start of each ring:

| Offset in the ring | Type | Content |
|---|---|---|
| 0 | long | The write position: the samples written since the start |
| 64 | long | The read position: the samples read or lost, written by the consumer |
| 128 | long | The samples the application dropped |
| 192 | | Unused: keeps the positions of two rings apart |
| 256 | 16 bytes × capacity | The slots |

A sample is two longs. Sample number `n` is in slot `n modulo capacity`:

| Offset in the slot | Content |
|---|---|
| 0 | The meter's index in the high 32 bits, the milliseconds since the start time in the low 32 |
| 8 | Nanoseconds for a timer, the bits of a float64 for a distribution summary |

- **Writing**: the sample, then the write position with release semantics.
- **Reading**: the write position with acquire semantics, then the samples. Under `OVERWRITE_OLDEST`, a sample may be
  overwritten while it is copied: read the write position again after the copy, and keep only the samples from
  `write position - capacity + 1`. The others are lost.
- **Under `DROP_NEWEST`**, the application writes only if `write position - read position` is below the capacity.

## `catalog-N`

The meters added and removed, in order. After the header, events one after the other, each on a multiple of 8 bytes:

| Offset in the event | Type | Content |
|---|---|---|
| 0 | int | The length of the event, a multiple of 8, or 0: no more events for now |
| 4 | int | 1 meter added, 2 meter removed, 3 continued in the next file |
| 8 | int | The meter's index, never given twice in a session. Not in an event of kind 3 |
| 12 | payload | Only in an event of kind 1 |

The length is written last, with release semantics, and read with acquire. The next file exists before the event that
leads to it.

The payload of a meter added:

1. its type (int): 1 timer, 2 distribution summary, 3 counter, 4 gauge, 5 time gauge, 6 function counter, 7 function
   timer, 8 long task timer;
2. its name, description and unit (strings), then its tags (map);
3. depending on the type:
   - **a counter**: its row in the `counters` files (int);
   - **types 4 to 8**, the polled meters: its row in the `polled` files (int);
   - **a timer or a distribution summary**: percentiles (list), percentile precision (optional int), percentile
     histogram (optional boolean), service level objectives (list), expected minimum and maximum (optional float64),
     expiry in nanoseconds (optional long), buffer length (optional int), scale (float64, 1 for a timer), by which the
     consumer multiplies each value, then its row in the `snapshots` files (optional int).

A setting the application did not give is absent, and the consumer's registry applies its own default.

## `counters-N`

After the header, one block for each ring, the shared one included. A block has one float64 for each row of the file: a
multiple of 8 rows, the same in all the `counters` files, deduced from the size.

**A counter's value is the sum of its row over all the blocks.** Each thread adds to the block of its ring, so that no
two threads write the same cache line; only the shared ring's block needs atomic additions. Rows are numbered from one
file to the next, and never given twice.

## `polled-N`

After the header, 512 rows of 4 float64, one row for each meter that a thread of the application reads at an interval:

| Type of meter | First | Second | Third |
|---|---|---|---|
| gauge | value | | |
| time gauge | value, in nanoseconds | | |
| function counter | count | | |
| function timer | count | total, in nanoseconds | |
| long task timer | active tasks | total, in nanoseconds | longest, in nanoseconds |

The fourth is unused. Rows are numbered from one file to the next, and never given twice. A meter enters the catalog
after its first values are written.

## `snapshots-N`

The statistics of each timer and distribution summary, which the consumer computes and the application reads. After the
header, 512 cache lines. A row takes as many whole lines as it needs, all in one file, and is numbered by its first line.
Lines are numbered from one file to the next, and never given twice.

With `p` the number of percentiles in the meter's catalog event:

| Offset in the row | Type | Content |
|---|---|---|
| 0 | long | The version: the snapshots written so far |
| 8 | 24 + 8 × p bytes | The snapshot of the last even version |
| 32 + 8 × p | 24 + 8 × p bytes | The snapshot of the last odd version |

A snapshot is the count (long), the total, the maximum (float64), then the value of each percentile (float64), in the
order of the catalog. A timer's are in nanoseconds. A percentile the consumer does not compute is `NaN`.

- **Writing**: the snapshot of the next version, in the place of the one before last, then the version with release
  semantics. Its values must not become visible before the previous version.
- **Reading**: the version with acquire semantics, then its snapshot, then the version again: if it changed, start over.

A consumer that stops while it writes therefore leaves the last snapshot whole, and the next one goes on from its
version.

## Changing the format

Any change to what is above, even an added meter type, needs a new `FileHeader.FORMAT_VERSION`, an update of this page
and a line in the changelog: applications and their consumer must then be [upgraded
together](operations.md#upgrading).
