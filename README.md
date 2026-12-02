# SSA-HPM Reproduction Guide

## Experiment artifacts (2026-12-03)

The release collects 12 stages of the single-core RV64 Rocket evaluation, from the original counter dump to tagged SSA-HPM and the bt8r boundary-trace comparator. The catalogue links each stage to its measurements, source and replay instructions. The long-window study uses identical ELFs for stock Rocket, tagged SSA-HPM and bt8r on CRC32, SLRE and picojpeg.

[实验目录与复现步骤 / Experiment catalogue](experiments/2026-12-03/README.md) · [Hardware sources](experiments/2026-12-03/hardware/) · [134 KiB long-window results](experiments/2026-12-03/long-window/REPORT.md) · [Release downloads](https://github.com/chfff123/SSA-HPM/releases/tag/experiments-2026-12-03) · [SHA-256 checksums](experiments/2026-12-03/SHA256SUMS)

## 1. Overview

This repository provides the modified Chipyard folders and a minimal SSA-HPM test case for reproducing the SSA-HPM context dump and offline parsing workflow.

The reproduction uses the following RISC-V binary:

```text
counter_min_test.riscv
```

The corresponding source file is:

```text
counter_min_test.c
```

The generated SSA-HPM dump file is:

```text
counter_min_context.bin
```

## 2. Chipyard version

This reproduction was tested with the following Chipyard version:

```bash
cd ~/chipyard

echo "Branch: $(git branch --show-current)"
echo "Commit: $(git rev-parse HEAD)"
echo "Describe: $(git describe --tags --always)"
git log -1 --oneline
```

Expected version:

```text
Branch: main
Commit: ee46501fcbc2b8ee5fec738ff370e0b25f2b912c
Describe: 1.13.0-634-gee46501f
ee46501f Merge pull request #2303 from ucb-bar/sc-config
```

## 3. Repository structure

The reproduction repository should contain the following folders:

```text
SSAHPM-repro/
├── generators/
├── libgloss/
└── tests/
    ├── counter_min_test.c
    ├── counter_min_test.riscv
    ├── parse_ssa_hpm_dump.py
    ├── ssa_hpm_dump.h
    └── other test/support files
```

The three main folders should be copied into Chipyard:

```text
generators/  ->  ~/chipyard/generators/
libgloss/    ->  ~/chipyard/toolchains/libgloss/
tests/       ->  ~/chipyard/tests/
```

Important: `libgloss` should be placed under:

```text
~/chipyard/toolchains/libgloss/
```

not directly under:

```text
~/chipyard/libgloss/
```

## 4. Replace modified folders

Assume the SSA-HPM reproduction repository is located at:

```text
~/SSAHPM-repro
```

and Chipyard is located at:

```text
~/chipyard
```

Set the paths:

```bash
export SSAHPM_REPO=~/SSAHPM-repro
export CHIPYARD_ROOT=~/chipyard
```

Copy the modified folders into Chipyard:

```bash
rsync -a "$SSAHPM_REPO/generators/" "$CHIPYARD_ROOT/generators/"
rsync -a "$SSAHPM_REPO/libgloss/" "$CHIPYARD_ROOT/toolchains/libgloss/"
rsync -a "$SSAHPM_REPO/tests/" "$CHIPYARD_ROOT/tests/"
```

## 5. Environment setup

Enter the Chipyard root directory:

```bash
cd "$CHIPYARD_ROOT"
```

Load the Chipyard environment if needed:

```bash
source env.sh
```

Check whether the RISC-V compiler is available:

```bash
which riscv64-unknown-elf-gcc
```

If this command returns nothing, the RISC-V toolchain is not correctly loaded.

## 6. Use the provided RISC-V binary

If `counter_min_test.riscv` is already included in the `tests` folder, you can directly run the simulation.

Check that the binary exists:

```bash
ls "$CHIPYARD_ROOT/tests/counter_min_test.riscv"
```

Then go directly to Section 8.

## 7. Optional: rebuild the RISC-V binary from source

If you want to rebuild `counter_min_test.riscv` from `counter_min_test.c`, enter the test directory:

```bash
cd "$CHIPYARD_ROOT/tests"
```

Compile the C source file:

```bash
riscv64-unknown-elf-gcc \
  -g3 -gdwarf-4 \
  -O0 \
  -fno-common \
  -fno-builtin-printf \
  -fno-inline \
  -fno-optimize-sibling-calls \
  -fno-omit-frame-pointer \
  -march=rv64ima_zicsr_zaamo_zalrsc \
  -mabi=lp64 \
  -mcmodel=medany \
  -I. \
  -c counter_min_test.c \
  -o counter_min_test.o
```

Set the libgloss build path:

```bash
export LIBGLOSS_BUILD="$CHIPYARD_ROOT/toolchains/libgloss/build-rv64ima-zicsr/rv64ima_zaamo_zalrsc_zicsr/lp64"
```

Check whether the required libgloss files exist:

```bash
ls "$LIBGLOSS_BUILD/misc/crt0.o"
ls "$LIBGLOSS_BUILD/libgloss_htif.a"
```

Link the final RISC-V binary:

```bash
riscv64-unknown-elf-gcc \
  -g3 -gdwarf-4 \
  -march=rv64ima_zicsr_zaamo_zalrsc \
  -mabi=lp64 \
  -mcmodel=medany \
  -nostartfiles \
  -static \
  -T htif.ld \
  "$LIBGLOSS_BUILD/misc/crt0.o" \
  counter_min_test.o \
  -Wl,--start-group \
  -lc_nano \
  "$LIBGLOSS_BUILD/libgloss_htif.a" \
  -lgcc \
  -Wl,--end-group \
  -o counter_min_test.riscv
```

Check the generated binary:

```bash
ls "$CHIPYARD_ROOT/tests/counter_min_test.riscv"
```

## 8. Run Verilator simulation

Enter the Verilator simulation directory:

```bash
cd "$CHIPYARD_ROOT/sims/verilator"
```

Run the test binary:

```bash
make CONFIG=RocketConfig run-binary BINARY=../../tests/counter_min_test.riscv
```

## 9. Locate the SSA-HPM dump file

After simulation, the test program should generate the following dump file:

```text
counter_min_context.bin
```

To locate it:

```bash
find "$CHIPYARD_ROOT/sims/verilator" -name "counter_min_context.bin"
```

A typical path may look like:

```text
~/chipyard/sims/verilator/out/counter_min_context.bin
```

or:

```text
~/chipyard/sims/verilator/counter_min_context.bin
```

The exact path depends on the simulator working directory and dump implementation.

## 10. Offline parsing

Use the offline parser in the `tests` folder.

A path-safe command is:

```bash
export BIN_PATH=$(find "$CHIPYARD_ROOT/sims/verilator" -name "counter_min_context.bin" | tail -n 1)

python3 "$CHIPYARD_ROOT/tests/parse_ssa_hpm_dump.py" \
  "$BIN_PATH" \
  --csv "$CHIPYARD_ROOT/sims/verilator/counter_min_test.csv" \
  --json "$CHIPYARD_ROOT/sims/verilator/counter_min_test.json"
```

If the dump file is inside:

```text
~/chipyard/sims/verilator/out/counter_min_context.bin
```

you can also run:

```bash
python3 "$CHIPYARD_ROOT/tests/parse_ssa_hpm_dump.py" \
  "$CHIPYARD_ROOT/sims/verilator/out/counter_min_context.bin" \
  --csv "$CHIPYARD_ROOT/sims/verilator/counter_min_test.csv" \
  --json "$CHIPYARD_ROOT/sims/verilator/counter_min_test.json"
```

The expected parsed output files are:

```text
counter_min_test.csv
counter_min_test.json
```

## 11. Expected outputs

After a successful run, the following files should be generated:

```text
counter_min_context.bin
counter_min_test.csv
counter_min_test.json
```

The binary dump file contains the raw SSA-HPM context records.

The CSV file is intended for quick inspection.

The JSON file is intended for structured offline analysis.

## 12. Troubleshooting

### Binary not found

If you see:

```text
Binary ../../tests/counter_min_test.riscv not found
```

check:

```bash
ls "$CHIPYARD_ROOT/tests/counter_min_test.riscv"
```

If the file does not exist, rebuild it using the commands in Section 7.

### libgloss files not found

If the following files are missing:

```text
misc/crt0.o
libgloss_htif.a
```

then the libgloss build output is missing:

```bash
ls "$LIBGLOSS_BUILD/misc/crt0.o"
ls "$LIBGLOSS_BUILD/libgloss_htif.a"
```

Make sure the modified `libgloss` folder has been copied to:

```text
~/chipyard/toolchains/libgloss/
```

### Dump file not found

If this command returns nothing:

```bash
find "$CHIPYARD_ROOT/sims/verilator" -name "counter_min_context.bin"
```

then check whether the simulation completed successfully.

Also make sure the test program uses the expected dump file name:

```text
counter_min_context.bin
```

Do not search for:

```text
ssa_hpm_context.bin
```

for this test case.

### Wrong relative path for parser

If you run the parser from:

```text
~/chipyard/sims/verilator/
```

then this relative path is valid:

```bash
python3 ../../tests/parse_ssa_hpm_dump.py
```

If you run the parser from:

```text
~/chipyard/sims/verilator/out/
```

then the correct relative path is:

```bash
python3 ../../../tests/parse_ssa_hpm_dump.py
```

Using the absolute path is safer:

```bash
python3 "$CHIPYARD_ROOT/tests/parse_ssa_hpm_dump.py"
```

## 13. Notes

The file names are fixed in this reproduction guide:

```text
Source file:      counter_min_test.c
Object file:      counter_min_test.o
RISC-V binary:    counter_min_test.riscv
Dump file:        counter_min_context.bin
CSV output:       counter_min_test.csv
JSON output:      counter_min_test.json
```
