# The consumer application in a container

The image is `ghcr.io/lolaf-org/micrometros-consumer`, tagged with each version and `latest`.

Applications and their consumer exchange metrics through files in memory, so their containers must share that memory:

```shell
docker volume create --driver local -o type=tmpfs -o device=tmpfs -o o=uid=1000,gid=1000,mode=0700 micrometros

docker run -d --user 1000:1000 -v micrometros:/dev/shm/micrometros --hostname your-application your-application

docker run -d --user 1000:1000 -v micrometros:/dev/shm/micrometros \
  -e LOADER_PATH=exporters/prometheus -p 127.0.0.1:8080:8080 ghcr.io/lolaf-org/micrometros-consumer
```

The metrics are then on http://localhost:8080/metrics.

Three rules:

- **The same volume, in the same place.** Mount it on `/dev/shm/micrometros` in every container, and leave
  `rootDirectory` to its default. Otherwise nothing is exported, with no error.
- **The same user.** The consumer must read and delete the files of the applications: give `--user` the user they run
  as. Otherwise its log says `Micrometros cannot list the sessions ...` and `AccessDeniedException`.
- **One consumer per volume**, for as many applications as you like.

Docker empties this volume when the last container using it stops. Keep the consumer running, or what an application
recorded just before it stopped is lost.

## Choosing the exporter

The image contains the OTLP and Prometheus exporters, both off. `LOADER_PATH` turns them on:

| `LOADER_PATH` | Exports with |
|---|---|
| `exporters/prometheus` | Prometheus |
| `exporters/otlp` | OTLP |
| `exporters/otlp,exporters/prometheus` | both: [say which applications each exports](exporters.md#several-exporters) |
| not set | the jars you mount in `/opt/micrometros/plugins`, if any |
| `plugins,exporters/otlp` | the jars in `plugins`, and OTLP |

## Settings

Give them as environment variables, or mount an `application.properties` in `/opt/micrometros/config`:

```shell
docker run ... -e MICROMETROS_CONSUMER_EXPORTER_OTLP_URL=http://collector:4318/v1/metrics ...
docker run ... -v ./config:/opt/micrometros/config:ro ...
```

- **Name your application containers**, with `--hostname`: an application's `instance` is its host name by default,
  which Docker makes up for each container.
- **Give the consumer 512 MB.** Its heap takes 65% of the container's limit; replace `JDK_JAVA_OPTIONS` to change that.
- **Count about 5 MB of shared memory for each application**, with the [default settings](operations.md#the-files).

## Examples to copy

- [`docker-compose.yml`](../micrometros-consumer-boot/src/main/docker/docker-compose.yml): an application and its
  consumer.
- [`kubernetes.yaml`](../micrometros-consumer-boot/src/main/docker/kubernetes.yaml): the same in one pod, the consumer
  as a sidecar. Needs Kubernetes 1.29.

## Building the image

```shell
./mvnw package -DskipTests
docker build -f micrometros-consumer-boot/src/main/docker/Dockerfile -t micrometros-consumer:dev .
```

To test it:

```shell
./mvnw verify -Ddocker.image=micrometros-consumer:dev
```
