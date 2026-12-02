# HTIF support for SSA-HPM

The Chipyard libgloss base is `39234a16247ab1fa234821b251f1e1870c3de343`. The SSA-HPM overlay in this directory provides the four- and five-argument HTIF calls and the open, openat and close paths used when a test writes its dump. The six source checksums are in `tests/libgloss-htif-sources.sha256`. The root installer places these files under `toolchains/libgloss/` in Chipyard.

The test driver builds for RV64IMA-FD with Zicsr and the LP64D ABI. The frozen test ELF is at `tests/counter_min_test.riscv`. Its linker script is `tests/htif.ld`. The package `01-counter-min.tar.gz` provides the reference `crt0.o`, `libgloss_htif.a`, and the exact command in `rebuild-elf.sh`. The long-window package also provides its own linked inputs under `sources/link/`.
