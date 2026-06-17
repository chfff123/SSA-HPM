#include <stdint.h>
#include "ssa_hpm_dump.h"

extern void _exit(int) __attribute__((noreturn));

#define NOINLINE __attribute__((noinline, noclone, used))
#define COUNTER_MIN_DUMP_PATH "counter_min_context.bin"

#define F2_PRE_NOPS 50
#define F3_NOPS 100
#define F2_POST_NOPS 70

#define WRITE_CSR_SSC_ENABLE(v)                                      \
    do {                                                             \
        uint64_t _ssa_hpm_csr_value = (uint64_t)(v);                 \
        asm volatile ("csrw 0x7EF, %0" :: "r"(_ssa_hpm_csr_value) : "memory"); \
    } while (0)

#define READ_CSR_SSC_ENABLE()                                        \
    ({                                                               \
        uint64_t _ssa_hpm_csr_value;                                 \
        asm volatile ("csrr %0, 0x7EF" : "=r"(_ssa_hpm_csr_value)); \
        _ssa_hpm_csr_value;                                          \
    })

#define READ_CSR_SSC_BASE()                                          \
    ({                                                               \
        uint64_t _ssa_hpm_csr_value;                                 \
        asm volatile ("csrr %0, 0x7F1" : "=r"(_ssa_hpm_csr_value)); \
        _ssa_hpm_csr_value;                                          \
    })

#define READ_CSR_SSC_NEXTFREE()                                      \
    ({                                                               \
        uint64_t _ssa_hpm_csr_value;                                 \
        asm volatile ("csrr %0, 0x7EA" : "=r"(_ssa_hpm_csr_value)); \
        _ssa_hpm_csr_value;                                          \
    })

#define COUNTED_NOP() asm volatile ("nop" ::: "memory")

NOINLINE void f3(void)
{
    for (int i = 0; i < F3_NOPS; ++i) {
        COUNTED_NOP();
    }
}

NOINLINE void f2(void)
{
    for (int i = 0; i < F2_PRE_NOPS; ++i) {
        COUNTED_NOP();
    }

    f3();

    for (int i = 0; i < F2_POST_NOPS; ++i) {
        COUNTED_NOP();
    }
}

void counter_min_finish(uint64_t sc_base, uint64_t nextfree)
    __attribute__((noreturn, noinline));

void counter_min_finish(uint64_t sc_base, uint64_t nextfree)
{
    int status = 0;
    int dump_rc = ssa_hpm_dump_snapshot(COUNTER_MIN_DUMP_PATH, sc_base, nextfree);

    if (dump_rc == SSA_HPM_DUMP_EOPEN) {
        int open_errno = ssa_hpm_dump_errno();
        status = 40 + ((open_errno >= 0 && open_errno < 80) ? open_errno : 0);
    } else if (dump_rc != SSA_HPM_DUMP_OK) {
        status = 30 - dump_rc;
    }

    _exit(status);
}

int main(void)
{
    WRITE_CSR_SSC_ENABLE(1);

    volatile uint64_t en = READ_CSR_SSC_ENABLE();
    if (en != 1) {
        return 2;
    }

    f2();

    uint64_t sc_base = READ_CSR_SSC_BASE();
    uint64_t nextfree = READ_CSR_SSC_NEXTFREE();
    WRITE_CSR_SSC_ENABLE(0);
    counter_min_finish(sc_base, nextfree);
}
