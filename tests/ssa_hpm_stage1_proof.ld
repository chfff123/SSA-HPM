OUTPUT_ARCH("riscv")
ENTRY(_start)

SECTIONS
{
  . = 0x80000000;

  .text : {
    *(.text.init)
    *(.text)
    *(.text.*)
  }

  .rodata : {
    *(.rodata)
    *(.rodata.*)
  }

  .data : {
    *(.data)
    *(.data.*)
  }

  .bss : {
    *(.bss)
    *(.bss.*)
    *(COMMON)
  }

  .tohost : ALIGN(64) {
    tohost = .;
    *(.tohost)
    fromhost = .;
  }

  . = ALIGN(16);
  PROVIDE(__stack_top = 0x82600000);
}
