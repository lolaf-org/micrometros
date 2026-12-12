#!/usr/bin/env bash
# Runs every benchmark, and writes results/jmh-result-<name>-<date>.json for each.
set -euo pipefail
cd "$(dirname "$0")"

DATE=$(date +%Y-%m-%d)
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
# The processors of the application, then of the consumer: fast cores, different for each.
CPUS="${BENCHMARK_CPUS:-6-8}"
export BENCHMARK_CONSUMER_CPUS="${BENCHMARK_CONSUMER_CPUS:-9-11,21-23}"
USAGE=org.lolaf.micrometros.benchmarks.usage.UsageProfiler

# run <name> <JMH arguments>
run() {
  taskset -c "$CPUS" "$JAVA" -jar target/benchmarks.jar -rf json -rff "results/jmh-result-$1-$DATE.json" "${@:2}"
}

mkdir -p results
run MicrometerRecordBenchmark-1-thread MicrometerRecordBenchmark -t 1 -prof gc
run MicrometerRecordBenchmark-2-threads MicrometerRecordBenchmark -t 2 -prof gc
run MicrometrosRecordBenchmark-1-thread MicrometrosRecordBenchmark -t 1 -prof gc
run MicrometrosRecordBenchmark-2-threads MicrometrosRecordBenchmark -t 2 -prof gc
run ConsumeBenchmark ConsumeBenchmark -prof gc
run ConsumerThroughputBenchmark ConsumerThroughputBenchmark -prof "$USAGE"
run ApplicationCostBenchmark-no-metrics ApplicationCostBenchmark -prof "$USAGE" -p metrics=NONE -p distribution=NONE
run ApplicationCostBenchmark ApplicationCostBenchmark -prof "$USAGE" -p metrics=PROMETHEUS,MICROMETROS
