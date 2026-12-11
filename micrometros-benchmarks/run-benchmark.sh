#!/usr/bin/env bash
# Runs every benchmark pinned to the fast cores, and keeps the results in results/<date>.
#
#   BENCHMARK_CPUS                 one processor per core to record on; found by itself when not set
#   BENCHMARK_CONSUMER_CPUS        where a consumer in another process runs; by default every other core
#   BENCHMARK_APPLICATION_SECONDS  the warm-up, then the measurement, of each application cost
#   BENCHMARK_APPLICATION_RUNS     how many times each application cost is measured, 5 by default
#
# Arguments go to JMH: ./run-benchmark.sh -f 1 -wi 1 -i 1 -w 100ms -r 100ms for a smoke run.
set -euo pipefail
cd "$(dirname "$0")"

JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JMH_ARGS=("$@")
SYSTEM_CPUS=/sys/devices/system/cpu
RECORD='\.MicrometrosRecordBenchmark\.'
MICROMETER='\.MicrometerRecordBenchmark\.'

# "0,2-4" to "0 2 3 4"
expand() {
  local range
  for range in ${1//,/ }; do
    seq "${range%-*}" "${range#*-}"
  done
}

siblings() {
  expand "$(cat "$SYSTEM_CPUS/cpu$1/topology/thread_siblings_list")"
}

die() {
  cat "$SYSTEM_CPUS/cpu$1/cache/index3/shared_cpu_list" 2>/dev/null || true
}

join() {
  sort -nu | paste -sd,
}

# The cores within 5% of the highest frequency, on the die of the fastest one, without their second threads.
fast_cpus() {
  local fastest_khz fastest cpu khz
  read -r fastest_khz fastest < <(
    for cpu in $(expand "$(cat $SYSTEM_CPUS/online)"); do
      echo "$(cat "$SYSTEM_CPUS/cpu$cpu/cpufreq/cpuinfo_max_freq") $cpu"
    done | sort -k1,1nr -k2,2n)
  for cpu in $(expand "$(cat $SYSTEM_CPUS/online)"); do
    khz=$(cat "$SYSTEM_CPUS/cpu$cpu/cpufreq/cpuinfo_max_freq")
    if ((khz * 100 >= fastest_khz * 95)) && [ "$(die "$cpu")" = "$(die "$fastest")" ] \
      && [ "$(siblings "$cpu" | sort -n | head -1)" = "$cpu" ]; then
      echo "$cpu"
    fi
  done | join
}

CPUS="${BENCHMARK_CPUS:-$(fast_cpus)}"
if [ -z "$CPUS" ]; then
  echo "The fast cores cannot be found: set BENCHMARK_CPUS" >&2
  exit 1
fi
CPUS_WITH_SIBLINGS=$(for cpu in $(expand "$CPUS"); do siblings "$cpu"; done | join)
OTHER_CPUS=$(comm -23 <(expand "$(cat $SYSTEM_CPUS/online)" | sort) <(expand "$CPUS_WITH_SIBLINGS" | sort) | join)
export BENCHMARK_CONSUMER_CPUS="${BENCHMARK_CONSUMER_CPUS:-$OTHER_CPUS}"

THREAD_COUNTS=()
for ((threads = 1; threads <= $(expand "$CPUS" | wc -l) && threads <= 8; threads *= 2)); do
  THREAD_COUNTS+=("$threads")
done

RESULTS="results/$(date +%Y-%m-%d)"
mkdir -p "$RESULTS"
{
  echo "recording on $CPUS, same-JVM consumer on $CPUS_WITH_SIBLINGS, other-process consumer on ${BENCHMARK_CONSUMER_CPUS:-the same}"
  echo "governor $(cat $SYSTEM_CPUS/cpu0/cpufreq/scaling_governor), mains power $(cat /sys/class/power_supply/*/online 2>/dev/null | sort -r | head -1)"
  "$JAVA" -version 2>&1
  lscpu
} > "$RESULTS/machine.txt"
head -2 "$RESULTS/machine.txt"

# jmh <cpus> <threads> <name> <arguments>
jmh() {
  local cpus=$1 threads=$2 name=$3
  shift 3
  taskset -c "$cpus" "$JAVA" -jar target/benchmarks.jar -rf json -rff "$RESULTS/$name-${threads}t.json" \
    -prof gc -bm avgt,sample -t "$threads" "$@" ${JMH_ARGS[@]+"${JMH_ARGS[@]}"}
}

jmh "$CPUS" 1 recording-parts '\.RecordingPartsBenchmark\.'
jmh "$CPUS" 1 consume-noop '\.ConsumeBenchmark\.' -p target=NOOP -p distribution=NONE
jmh "$CPUS" 1 consume-prometheus '\.ConsumeBenchmark\.sample' -p target=PROMETHEUS
for threads in "${THREAD_COUNTS[@]}"; do
  # Simple keeps no buckets, so it has no histogram to compare.
  jmh "$CPUS" "$threads" micrometer-simple "${MICROMETER}timer" -p registry=SIMPLE -p distribution=NONE,PERCENTILES
  jmh "$CPUS" "$threads" micrometer-timer "${MICROMETER}timer" -p registry=PROMETHEUS,OTLP
  jmh "$CPUS" "$threads" micrometer-others "${MICROMETER}(summary|counter)" -p distribution=NONE

  # The only run that compares the cached clock and the system's: the others use the default, the system's.
  jmh "$CPUS" "$threads" micrometros-alone "$RECORD" -p consumer=NONE -p distribution=NONE
  jmh "$CPUS" "$threads" micrometros-other-process-timer "${RECORD}timer" -p consumer=OTHER_PROCESS -p cachedClock=false
  jmh "$CPUS" "$threads" micrometros-other-process-others "${RECORD}(summary|counter)" \
    -p consumer=OTHER_PROCESS -p distribution=NONE -p cachedClock=false
  jmh "$CPUS_WITH_SIBLINGS" "$threads" micrometros-same-jvm-timer "${RECORD}timer" -p consumer=SAME_JVM -p cachedClock=false
  jmh "$CPUS_WITH_SIBLINGS" "$threads" micrometros-same-jvm-others "${RECORD}(summary|counter)" \
    -p consumer=SAME_JVM -p distribution=NONE -p cachedClock=false
done

# One ring for all the threads but one, which share the shared ring.
jmh "$CPUS" "${THREAD_COUNTS[-1]}" micrometros-shared-ring "${RECORD}timer" \
  -p rings=1 -p distribution=NONE -p consumer=NONE,OTHER_PROCESS -p cachedClock=false

APPLICATION_COST="$RESULTS/application-cost.csv"
APPLICATION_COST_SUMMARY="$RESULTS/application-cost-summary.csv"
rm -f "$APPLICATION_COST"
# The application on one fast core, a consumer in another process on the others: each JVM has cores of its own.
APPLICATION_CPUS=$(siblings "${CPUS%%,*}" | join)
APPLICATION_CONSUMER_CPUS=$(comm -23 <(expand "$CPUS_WITH_SIBLINGS" | sort) <(expand "$APPLICATION_CPUS" | sort) | join)
echo "application cost: application on $APPLICATION_CPUS, consumer on ${APPLICATION_CONSUMER_CPUS:-$BENCHMARK_CONSUMER_CPUS}" \
  >> "$RESULTS/machine.txt"
application_cost() {
  BENCHMARK_CONSUMER_CPUS="${APPLICATION_CONSUMER_CPUS:-$BENCHMARK_CONSUMER_CPUS}" taskset -c "$APPLICATION_CPUS" \
    "$JAVA" -Xms1g -Xmx1g -XX:+UseG1GC \
    -cp target/benchmarks.jar org.lolaf.micrometros.benchmarks.application.ApplicationCost \
    "$1" "$2" "${BENCHMARK_APPLICATION_SECONDS:-60}" "$APPLICATION_COST"
}
# Runs interleaved, so that a slower period of the machine weighs on every case alike.
for ((run = 1; run <= ${BENCHMARK_APPLICATION_RUNS:-5}; run++)); do
  application_cost NONE NONE
  for distribution in NONE HISTOGRAM PERCENTILES; do
    for metrics in PROMETHEUS MICROMETROS_SAME_JVM MICROMETROS_OTHER_PROCESS MICROMETROS_OTHER_PROCESS_CACHED_CLOCK; do
      application_cost "$metrics" "$distribution"
    done
  done
done
"$JAVA" -cp target/benchmarks.jar org.lolaf.micrometros.benchmarks.application.ApplicationCostSummary \
  "$APPLICATION_COST" "$APPLICATION_COST_SUMMARY"
column -s, -t "$APPLICATION_COST_SUMMARY"

RING_LOSS="$RESULTS/ring-loss.csv"
rm -f "$RING_LOSS"
for distribution in NONE PERCENTILES; do
  taskset -c "$CPUS_WITH_SIBLINGS" "$JAVA" -XX:+UseG1GC -cp target/benchmarks.jar \
    org.lolaf.micrometros.benchmarks.application.RingLoss "$distribution" 6 "$RING_LOSS"
done
column -s, -t "$RING_LOSS"

THROUGHPUT="$RESULTS/consumer-throughput.csv"
rm -f "$THROUGHPUT"
for target_distribution in "NOOP NONE" "PROMETHEUS NONE" "PROMETHEUS HISTOGRAM" "PROMETHEUS PERCENTILES"; do
  for recorders in 1 2 4; do
    # shellcheck disable=SC2086 # two arguments
    taskset -c "$CPUS_WITH_SIBLINGS" "$JAVA" -XX:+UseG1GC -cp target/benchmarks.jar \
      org.lolaf.micrometros.benchmarks.application.ConsumerThroughput $target_distribution "$recorders" 5 "$THROUGHPUT"
  done
done
column -s, -t "$THROUGHPUT"
