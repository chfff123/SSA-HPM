# SSA-HPM Reproduction Guide

## 1. Chipyard version

This repository is tested on the following Chipyard version:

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

## 2. Replace modified folders

Assume the SSA-HPM reproduction repository is located at:

```bash
~/SSAHPM-repro
```

and Chipyard is located at:

```bash
~/chipyard
```

Set paths:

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

Note: in Chipyard, the `libgloss` folder should be placed under:

```text
~/chipyard/toolchains/libgloss
```

not directly under:

```text
~/chipyard/libgloss
```

## 3. Compile the RISC-V test binary

Enter the Chipyard test directory:

```bash
cd "$CHIPYARD_ROOT/tests"
```

Set the test name:

```bash
export TEST_NAME=counter_min_test
```

Compile the C file into an object file:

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
  -c ${TEST_NAME}.c \
  -o ${TEST_NAME}.o
```

Link the final RISC-V binary:

```bash
export LIBGLOSS_BUILD="$CHIPYARD_ROOT/toolchains/libgloss/build-rv64ima-zicsr/rv64ima_zaamo_zalrsc_zicsr/lp64"

riscv64-unknown-elf-gcc \
  -g3 -gdwarf-4 \
  -march=rv64ima_zicsr_zaamo_zalrsc \
  -mabi=lp64 \
  -mcmodel=medany \
  -nostartfiles \
  -static \
  -T htif.ld \
  "$LIBGLOSS_BUILD/misc/crt0.o" \
  ${TEST_NAME}.o \
  -Wl,--start-group \
  -lc_nano \
  "$LIBGLOSS_BUILD/libgloss_htif.a" \
  -lgcc \
  -Wl,--end-group \
  -o ${TEST_NAME}.riscv
```

Check whether the required libgloss files exist:

```bash
ls "$LIBGLOSS_BUILD/misc/crt0.o"
ls "$LIBGLOSS_BUILD/libgloss_htif.a"
```

If the above files do not exist, the `libgloss` build output is missing, and Chipyard/libgloss needs to be built first.

## 4. Run Verilator simulation

Enter the Verilator simulation directory:

```bash
cd "$CHIPYARD_ROOT/sims/verilator"
```

Run the compiled binary:

```bash
make CONFIG=RocketConfig run-binary BINARY=../../tests/${TEST_NAME}.riscv
```

For example, if `TEST_NAME=counter_min_test`, the actual command is:

```bash
make CONFIG=RocketConfig run-binary BINARY=../../tests/counter_min_test.riscv
```

If you want to run `finaltest.riscv` instead, then the previous compilation step should also use:

```bash
export TEST_NAME=finaltest
```

Do not compile `counter_min_test.riscv` but run `finaltest.riscv`; the names must match.

## 5. Locate the dumped SSA-HPM binary file

After simulation, the SSA-HPM context dump file should be generated as:

```text
ssa_hpm_context.bin
```

The exact output directory depends on the dump path used in the modified simulator code. To locate it:

```bash
find "$CHIPYARD_ROOT/sims/verilator" -name "ssa_hpm_context.bin"
```

For example, if the file is found at:

```text
~/chipyard/sims/verilator/out/ssa_hpm_context.bin
```

then parse it using the offline parser.

## 6. Offline parsing

Use the parser in the `tests` folder:

```bash
export BIN_PATH=$(find "$CHIPYARD_ROOT/sims/verilator" -name "ssa_hpm_context.bin" | tail -n 1)

python3 "$CHIPYARD_ROOT/tests/parse_ssa_hpm_dump.py" \
  "$BIN_PATH" \
  --csv "$CHIPYARD_ROOT/sims/verilator/${TEST_NAME}.csv" \
  --json "$CHIPYARD_ROOT/sims/verilator/${TEST_NAME}.json"
```

For example:

```bash
python3 "$CHIPYARD_ROOT/tests/parse_ssa_hpm_dump.py" \
  "$CHIPYARD_ROOT/sims/verilator/out/ssa_hpm_context.bin" \
  --csv "$CHIPYARD_ROOT/sims/verilator/counter_min_test.csv" \
  --json "$CHIPYARD_ROOT/sims/verilator/counter_min_test.json"
```

The generated files are:

```text
counter_min_test.csv
counter_min_test.json
```

## Notes

The test name must be consistent across compilation, simulation, and offline parsing.

For example, if the source file is:

```text
counter_min_test.c
```

then the compiled binary should be:

```text
counter_min_test.riscv
```

the simulation command should be:

```bash
make CONFIG=RocketConfig run-binary BINARY=../../tests/counter_min_test.riscv
```

and the parsed output files should be:

```text
counter_min_test.csv
counter_min_test.json
```

If the source file is:

```text
finaltest.c
```

then use:

```bash
export TEST_NAME=finaltest
```

and keep the same name throughout the whole workflow.
