riscv64-unknown-elf-gcc \
  -march=rv64ima_zicsr_zaamo_zalrsc \
  -mabi=lp64 \
  -mcmodel=medany \
  -nostdlib -nostartfiles \
  -static \
  -T htif.ld \
  ssa_hpm_stage1_demo_fixed_exit.c \
  -lgcc \
  -o ssa_hpm_stage1_demo_fixed_exit.riscv
