# Long-window test harness

`sources/pair-window.c` runs a fixed number of workload iterations within one measurement window. The three workload adapters are under `sources/embench/src/`. The target uses the same ELF in the native, tagged, and bt8r runs. The frozen ELF fingerprints, reference values and run methods are under `experiments/2026-12-03/long-window/` in the repository.

Download `12-long-window-134kib.tar.gz` and `12-retention-analysis.tar.gz` from the `experiments-2026-12-03` Release. The main package contains the executable models, shared libraries, ELF inputs, and raw streams. The reproduction commands are in the root README.
