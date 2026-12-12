# Contributing to Micrometros

Issues and pull requests are welcome. The most useful thing a change can be is *narrow*: one topic, tests that fail
without it, and a description of what you measured.

## Building

```bash
./mvnw -T1C clean verify
```

The plugin versions, the test libraries and the release setup come from the parent POM,
[`org.lolaf:lolaf-parent`](https://github.com/lolaf-org/parent-pom); its README lists the properties a module can set.

**JDK 17 or newer is required to build**, even though the libraries run on Java 11: the consumer application and the
tests need 17. No toolchains are needed. **Build on Linux**, the only system Micrometros is tested on.

The tests of the container image are skipped unless you [name an image](docs/docker.md#building-the-image).

## What the build checks, beyond the tests

- **Javadoc references.** A `{@link}`, `@see` or `@throws` that does not resolve is an error, as is raw HTML in a
  comment: write `{@code List<String>}`, not `List<String>`.
- **Licence headers.** Every source file carries the Apache header; `./mvnw license:format` adds it to a new file.
- **Enforcer rules**, which state the Maven and JDK minimums, and forbid a release depending on a snapshot.

## Changes to recording

Recording, from `timer.record(...)` to the write in shared memory, is why this library exists. On that path:

- **Nothing allocates, waits or takes a lock**: no strings, no boxing, no collections, no capturing lambdas.
- **If a change is not obviously free, measure it**, and put the numbers before and after in the pull request:

  ```bash
  ./mvnw package -DskipTests -pl micrometros-benchmarks -am
  java -jar micrometros-benchmarks/target/benchmarks.jar MicrometrosRecordBenchmark -prof gc
  ```

## Changes to the files

Applications and their consumer are upgraded separately, so the files they share are a contract. Read [The file
format](docs/format.md) before changing what is written there: any change needs a new format version.

## Pull requests

Work on a branch, open a PR against `main`, and let CI finish. There is no CLA: contributions are under the [Apache
License 2.0](LICENSE.txt), the same licence the project ships under.

Security problems do not go in an issue or a PR: see [SECURITY.md](SECURITY.md).
