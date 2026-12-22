# AEGIS simulation engine

## Running

Rebuild the API and sensor simulator after pulling these changes. The simulator sends POST /api/sensors/events/batch with an object containing an events array. The existing single-event endpoint and /api/simulation/targets contract remain available.

The response contains accepted, duplicates and rejected counts. Invalid individual events are recorded in sensor_dead_letters. Malformed JSON for the entire HTTP request is rejected at the request boundary. Accepted events and outbox entries commit together. Kafka publication is retried by the existing outbox worker.

## Model

The engine advances a city weather process and eight ward factors once per cycle. It precomputes seasonal means for each department and ward. The local calendar uses Asia/Kolkata. Traffic has weekday and weekend rush peaks, lighting follows daylight, electricity load and transformer temperature respond to heat, and air quality responds to traffic and wind. Rainfall uses wet/dry transitions with log-normal wet intensity. Alternating WF assets report rainfall in mm/h and flood depth in metres. TR and VP use Poisson draws.

For a continuous sensor, the centered deviation follows the exact OU transition

    phi = exp(-dt / tau)
    devNext = phi * dev + sigma * sqrt(1 - phi^2) * N(0,1)

The configured department noise is the stationary standard deviation of this latent deviation. Calibration and regime shifts are added outside the recurrence. The elapsed time is measured from the last emitted sample for that asset. Target scaling, bounds and sensor faults can change the spread of the final reported value.

The engine schedules time-based incidents and sensor faults using exponential hazard probabilities. Incidents have ramp and decay envelopes. Status is computed from the reported value using department thresholds, hysteresis and a minimum dwell. A dropout emits no event. Spikes, stuck values, drift, duplicate IDs, late timestamps and malformed timestamps are also supported.

## Configuration

| Environment variable | Default | Meaning |
| --- | --- | --- |
| SIMULATOR_SEED | 42 | Global seed for separate deterministic random streams |
| SIMULATOR_START_INSTANT | empty | ISO instant for virtual time; empty uses the real clock |
| SIMULATOR_BATCH_SIZE | 100 | Round-robin assets sampled per cycle, 1 to 384 |
| SIMULATOR_INTERVAL_MS | 10000 | Delay between cycles |
| SIMULATOR_TAU_SECONDS | 120 | OU correlation time |
| SIMULATOR_SCALE_TAU_SECONDS | 30 | Target response time |
| SIMULATOR_DWELL_SECONDS | 20 | Minimum status candidate dwell |
| SIMULATOR_INCIDENT_RATE_PER_HOUR | 0.12 | Per-asset incident hazard |
| SIMULATOR_FAULT_RATE_PER_HOUR | 0.08 | Per-asset fault hazard |
| SIMULATOR_WARD_RATE_PER_HOUR | 0.3 | Per-ward incident hazard |
| SIMULATOR_DROPOUT_SECONDS | 1200 | Minimum dropout duration |
| SIMULATOR_FAULT_WEIGHTS | 15,25,15,25,10,8,2 | Relative weights for stuck, drift, dropout, spike, duplicate, late, malformed |
| SIMULATOR_TRUTH_PATH | data/simulation-truth.csv | CSV destination outside Compose |

Compose stores the CSV in the simulator-truth volume. Each row records asset ID, type, start, scheduled end and severity. Point faults have equal start and end. Ward incidents are recorded for affected sampled assets. The file is appended across restarts, so use a separate path or volume for each evaluation run.

For repeatable wire events, use the same seed, virtual start instant, interval, batch size, fault settings and target sequence. Virtual time advances by the configured interval per generated cycle. Live mode uses actual clock times and cannot reproduce identical timestamps across runs. Database-generated identifiers and wall-clock processing timestamps are outside the deterministic simulation.

## Verification

Run the backend Gradle test tasks for OU spread, deterministic replay, fault coverage, dwell, count distribution, target ramps and batch validation. Validate Oracle batch writes, Kafka outbox delivery, offline detection and CSV volume persistence against the running Compose stack before relying on end-to-end results.
