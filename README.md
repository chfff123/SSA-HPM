# SSA-HPM Reproduction Guide

SSA-HPM extends a single-core, single-retirement RV64 Rocket with hardware counters indexed by machine calling context. Each context accumulates exclusive cycle, time, retired instructions, data-cache acquire events, data-cache blocked cycles, and data TLB misses. The current implementation is **tagged**. Two tagged accumulator banks retain pending values across calls and returns to reduce trips to the monitor ROM. The original precise implementation, address-indexed variant, and same-core boundary-trace designs provide the comparison baselines.

## 1. Repository structure

| Directory | Contents |
| --- | --- |
| `generators/chipyard/` | Monitor ROM and Chipyard system integration |
| `generators/rocket-chip/` | Rocket retirement hooks, CSR counters, and tagged writeback |
| `libgloss/` | HTIF file-output support used by the bare-metal tests |
| `tests/` | Minimum counter test source and RISC-V ELF, strict dump parser, corrected historical assembly proof, and long-window harness sources |
| `experiments/2026-12-03/` | Frozen baseline and comparator sources, data tables, verification scripts, and the Chinese coauthor handoff |

The six top-level hardware source files installed by the script are the exact tagged sources used for the published results. Check them against `tests/ssa-hpm-tagged-sources.sha256`. The historical directory `experiments/2026-12-03/hardware/history/` retains the exact early worktree sources for counter-boundary correction and ROM optimization. The baseline `precise` patches and `bt8/bt8r` RTL are under `experiments/2026-12-03/hardware/`.

## 2. Chipyard version

Prepare a dedicated Chipyard checkout with its submodules and Verilator environment. The tested revisions are:

| Component | Commit |
| --- | --- |
| Chipyard | `ee46501fcbc2b8ee5fec738ff370e0b25f2b912c` |
| Rocket Chip | `8f1e33b253e3bce741861c0a2e3ba8b7ff85b292` |
| libgloss | `39234a16247ab1fa234821b251f1e1870c3de343` |

The source build requires the normal Chipyard environment with Verilator. The Release walkthrough in section 5 also supports experiments with the published simulator and Python 3 on x86-64 Linux.

## 3. Install the modified files and build RocketConfig

Run these commands from the SSA-HPM repository. Adjust `chipyard` to the location of the prepared checkout. The installer verifies the three revisions, the six hardware files and the six HTIF files, then installs them at their Chipyard paths.

```bash
repo=$(pwd -P)
chipyard="$HOME/chipyard"
bash "$repo/scripts/install-chipyard-overlay.sh" "$chipyard"
(
  cd "$chipyard"
  source ./env.sh
  export JAVA_TOOL_OPTIONS="-Xmx3200m -Xss2m -XX:+UseSerialGC -XX:ActiveProcessorCount=3 -Dsbt.task.cpus=2"
  make -C sims/verilator -j4 CONFIG=RocketConfig verilog
  make -C sims/verilator -j4 CONFIG=RocketConfig
)
```

The JVM settings above were verified on the Ubuntu build host. Initialize the Conda shell hook for your installation before sourcing Chipyard's environment.

Chipyard writes the model to `sims/verilator/simulator-chipyard.harness-RocketConfig`. When rebuilding a test ELF, use the RV64 toolchain and patched HTIF library. The original minimum ELF is already included at `tests/counter_min_test.riscv`. Its SHA-256 is `db5949894b722c4e3b61dc8d7ce7907df5b667f08c3c759281a1ac3ae3aef8d7`. The linker script and file-output sources are described in `libgloss/SSA-HPM.md`.

## 4. Run the minimum counter test and parse the dump

Run from the same SSA-HPM checkout and keep `repo` and `chipyard` from section 3. The simulator writes the dump into a fresh directory.

```bash
out=$(mktemp -d "$HOME/ssa-hpm-min.XXXXXXXX")
elf="$repo/tests/counter_min_test.riscv"
ini="$chipyard/generators/testchipip/src/main/resources/dramsim2_ini"
(
  cd "$chipyard"
  source ./env.sh
  cd "$out"
  "$chipyard/sims/verilator/simulator-chipyard.harness-RocketConfig" \
    +permissive +verilator+seed+1 +dramsim "+dramsim_ini_dir=$ini" \
    +max-cycles=30000000 "+loadmem=$elf" +permissive-off "$elf"
)
python3 -B "$repo/tests/parse_ssa_hpm_dump.py" \
  "$out/counter_min_context.bin" --strict \
  --csv "$out/dump.csv" --json "$out/dump.json"
```

For the published tagged model, the 137,392-byte dump contains two valid contexts, `f2` and `f2/f3`. The aggregate counts are **3,710 cycles**, **1,797 retired instructions**, **2 data-cache acquire events**, **269 blocked cycles** and **0 data TLB misses**. The parser reports decoded callee PCs and checks dictionary reachability in strict mode. The original November minimum test can be replayed with the model, test and parser in the `01-counter-min.tar.gz` archive.

A rebuild from this overlay generated all 485 RTL files byte for byte as in the experiment package. The rebuilt simulator also reproduced the frozen tagged profile for the single-iteration CRC32 run at 31,736 target cycles.

## 5. Download the experiments and reproduce the comparisons

Open this repository in GitHub, choose **Releases**, select `experiments-2026-12-03` and expand **Assets**. Download `SHA256SUMS`, `12-long-window-134kib.tar.gz`, and `12-retention-analysis.tar.gz` into the same directory on the Ubuntu filesystem.

```bash
(
  set -e
  sha256sum --check --ignore-missing SHA256SUMS
  tar -xzf 12-long-window-134kib.tar.gz
  tar -xzf 12-retention-analysis.tar.gz
  cd 12-long-window-134kib
  sha256sum --check --quiet SHA256SUMS
  python3 -B methods/verify.py crc32 slre picojpeg
  python3 -B methods/verify_scaling.py
  out=$(mktemp)
  python3 -B methods/retention_impact.py > "$out"
  cmp results/retention-impact.json "$out"
  python3 -B methods/run_case.py crc32 bt8r 1 replay
)
```

The checker validates 234 counter fields per monitoring model across three matched workloads. The final command starts a fresh one-iteration CRC32 simulation. The tagged core uses 122,817 µm² in the matched Nangate45 implementation, 4,904 µm² less than precise. In the three long windows its compact snapshots are 312 B, 1,016 B and 1,336 B. The matched scope, runtime overhead and limitations of the offline 134 KiB retention comparison are in `experiments/2026-12-03/long-window/REPORT.md` and `long-window/RETENTION.md` within that experiment directory.

All 12 experiment groups, additional baselines and physical implementation evidence are listed in `experiments/2026-12-03/README.md`. For a Chinese guide to the design, results, downloads, reproduction and manuscript, open `experiments/2026-12-03/COAUTHOR-HANDOFF.zh-CN.md`.
