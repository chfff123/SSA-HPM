# SSA-HPM

SSA-HPM extends a single-core RV64 Rocket with hardware performance counters indexed by machine calling context. It accumulates exclusive events along each calling path and exports a compact snapshot when the measurement window ends. The default implementation on `main` is **tagged**, which uses two context-tagged accumulator banks to reduce trips to the monitor ROM.

| Result | Verified measurement |
| --- | --- |
| Counter accuracy | Both tagged SSA-HPM and the `bt8r` boundary tracer matched their independent RTL event references on all 234 counter fields per model across three long-window workloads. |
| Hardware cost | The tagged execution core uses 122,817 µm² after routing in Nangate45 at the typical corner and a 5 ns clock target. It saves 4,904 µm² (3.84%) relative to `precise` and adds 46.02% relative to stock Rocket. The monitor ROM uses 2,626 µm². Target memory reservation is 134 KiB. |
| Execution overhead | In the 22-program same-driver comparison, tagged SSA-HPM adds 27.06% in geometric-mean target cycles. The `bt8` tracer matches stock cycles in all 22 programs with a receiver accepting one byte per cycle. |
| Long-window retention | Across three long windows with stable path sets, tagged SSA-HPM exports 312 B, 1,016 B, and 1,336 B. Capping each recorded bt8r stream offline at 134 KiB changes 68 of 234 accumulated fields. Each workload retains the same top exclusive-cycle hotspot. |

## 1. Quick start with the published models

Use x86-64 Ubuntu or a compatible Linux host with Python 3, Bash, tar and sha256sum. For simulator runs, put the working directory on the Linux system filesystem.

1. Open the GitHub repository `chfff123/SSA-HPM`. From **Releases**, select `experiments-2026-12-03` and expand **Assets**.
2. Download `SHA256SUMS`, `12-long-window-134kib.tar.gz`, and `12-retention-analysis.tar.gz`. Put them in `~/ssa-hpm-repro`. Extract both packages into this same directory so the retention script and its reference output join the long-window files.
3. Run the following from a Linux terminal.

```bash
(
  set -e
  cd "$HOME/ssa-hpm-repro"
  sha256sum --check --ignore-missing SHA256SUMS
  tar -xzf 12-long-window-134kib.tar.gz
  tar -xzf 12-retention-analysis.tar.gz
  cd 12-long-window-134kib
  sha256sum --check --quiet SHA256SUMS
  python3 -B methods/verify.py crc32 slre picojpeg
  python3 -B methods/verify_scaling.py
  out=$(mktemp)
  trap 'rm -f -- "$out"' EXIT
  python3 -B methods/retention_impact.py > "$out"
  cmp results/retention-impact.json "$out"
)
```

This checks the published inputs and reconstructs the counters and retention result from the captured streams. `cmp` exits silently on a byte-for-byte match. The matched ELF hashes and target cycles are in `results/verified-*.json`. Per-path comparisons are in `results/contexts-*.csv`. Raw simulation data and run receipts are in `runs/window/`.

To start the models and collect fresh output, run one CRC32 iteration under tagged SSA-HPM and bt8r. The published references report 31,736 and 29,930 target cycles, respectively. The bt8r stream is 5,243 bytes. The commands print the run receipt location under `runs/replay/`.

```bash
(
  set -e
  cd "$HOME/ssa-hpm-repro/12-long-window-134kib"
  python3 -B methods/run_case.py crc32 ssa 1 replay
  python3 -B methods/run_case.py crc32 bt8r 1 replay
)
```

## 2. What the hardware records

A context is identified by its parent context and the callee entry address. On retirement of a recognized call or return, the hardware attributes the interval ending at that boundary to the outgoing context. Each context reports cycle, time, retired instructions, data-cache acquire events, data-cache blocked cycles, and data TLB misses. Cycle and time use the same core clock in the matched long-window experiments.

The target reserves 2 KiB for the stack, 4 KiB for the dictionary, and 128 KiB for fixed-size records. An experimental compact snapshot contains a 56-byte header and 64 bytes per valid context. The boundary tracer retains event order. The 134 KiB trace limit is an offline prefix of a measured stream. All three bt8r runs used a receiver accepting one byte per cycle and recorded zero FIFO drops. Accuracy refers to each monitored execution and its own event stream. The evaluation covers a single-retirement RV64 Rocket.

## 3. Repository structure

| Path | Contents |
| --- | --- |
| `generators/chipyard/` | Monitor ROM and Chipyard system integration |
| `generators/rocket-chip/` | Rocket retirement hooks, CSR counters, and tagged writeback |
| `libgloss/` | HTIF file-output patches and RV64 test linking notes |
| `tests/` | Minimum test and RISC-V ELF, strict dump parser, assembly regression, and long-window harness sources |
| `scripts/install-chipyard-overlay.sh` | Install the verified tagged sources and HTIF patches into the pinned Chipyard checkout |
| `experiments/2026-12-03/` | Data tables, replay code, comparator RTL, snapshots of earlier designs, and the Chinese coauthor handoff |

The six current hardware sources are pinned by `tests/ssa-hpm-tagged-sources.sha256`. The early counter-boundary and ROM worktree changes are in `experiments/2026-12-03/hardware/history/`. The `precise` patches and `bt8/bt8r` RTL are in the parent hardware directory.

## 4. Rebuild RocketConfig from source

Prepare a dedicated Chipyard checkout with its initialized submodules, Conda environment, and Verilator toolchain. Use the following revisions.

| Component | Commit |
| --- | --- |
| Chipyard | `ee46501fcbc2b8ee5fec738ff370e0b25f2b912c` |
| Rocket Chip | `8f1e33b253e3bce741861c0a2e3ba8b7ff85b292` |
| libgloss | `39234a16247ab1fa234821b251f1e1870c3de343` |

Initialize the Conda shell hook for your Chipyard installation. Run from the SSA-HPM repository root and adjust `chipyard` to the prepared checkout. The installer checks the revisions and source checksums, then installs the six hardware files and six HTIF files into Chipyard.

```bash
repo=$(pwd -P)
chipyard="$HOME/chipyard"
(
  set -e
  bash "$repo/scripts/install-chipyard-overlay.sh" "$chipyard"
  cd "$chipyard"
  source ./env.sh
  export JAVA_TOOL_OPTIONS="-Xmx3200m -Xss2m -XX:+UseSerialGC -XX:ActiveProcessorCount=3 -Dsbt.task.cpus=2"
  make -C sims/verilator -j4 CONFIG=RocketConfig verilog
  make -C sims/verilator -j4 CONFIG=RocketConfig
)
```

The model is written to `sims/verilator/simulator-chipyard.harness-RocketConfig` under Chipyard. In the verified Ubuntu rebuild, all 485 generated RTL files matched the experiment release byte for byte, and the rebuilt model reproduced the single-iteration CRC32 tagged profile.

### Run the minimum counter test

Keep `repo` and `chipyard` set as above. The repository includes `tests/counter_min_test.riscv`, with SHA-256 `db5949894b722c4e3b61dc8d7ce7907df5b667f08c3c759281a1ac3ae3aef8d7`. See `libgloss/SSA-HPM.md` for the linker inputs and ELF rebuild recipe.

```bash
(
  set -e
  out=$(mktemp -d "$HOME/ssa-hpm-min.XXXXXXXX")
  elf="$repo/tests/counter_min_test.riscv"
  ini="$chipyard/generators/testchipip/src/main/resources/dramsim2_ini"
  cd "$chipyard"
  source ./env.sh
  cd "$out"
  "$chipyard/sims/verilator/simulator-chipyard.harness-RocketConfig" \
    +permissive +verilator+seed+1 +dramsim "+dramsim_ini_dir=$ini" \
    +max-cycles=30000000 "+loadmem=$elf" +permissive-off "$elf"
  python3 -B "$repo/tests/parse_ssa_hpm_dump.py" \
    "$out/counter_min_context.bin" --strict \
    --csv "$out/dump.csv" --json "$out/dump.json"
  printf 'Results: %s\n' "$out"
)
```

For the published tagged model, the 137,392-byte dump contains the two valid contexts `f2` and `f2/f3`. The aggregate counts are 3,710 cycles, 3,710 time ticks, 1,797 retired instructions, 2 data-cache acquire events, 269 blocked cycles and 0 data TLB misses. The historical original-version test, simulator and parser are also available in `01-counter-min.tar.gz`.

## 5. Find the experiment evidence

The release contains 12 experiment groups. Use the files below to find the report and then the corresponding evidence package.

| What you want to inspect | Start here |
| --- | --- |
| All packages and what they contain | `experiments/2026-12-03/README.md` and `artifacts.json` in that directory |
| Matched area and cycle results for the hardware revisions | Packages 07, 09 and 10. Start with `physical-closed45.csv`, `routed.json`, and `tagged-core.json`. |
| Same-core comparison, link bandwidth, and software decisions | Package 11. See `results/natural.csv`, `results/bandwidth.csv`, and `results/held-out.csv`. |
| 134 KiB long-window protocol and retention sensitivity | `experiments/2026-12-03/long-window/REPORT.md` and `RETENTION.md` in the same directory. Use both package 12 archives to reproduce the results. |
| Chinese guide for coauthors | `experiments/2026-12-03/COAUTHOR-HANDOFF.zh-CN.md` |
