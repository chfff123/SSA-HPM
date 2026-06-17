#include <stdint.h>
#include "ssa_hpm_dump.h"

extern void _exit(int) __attribute__((noreturn));

volatile uint64_t g_sink = 0;

#define NOINLINE __attribute__((noinline))
#define EXPECTED_FINAL 0x8db92b1a041108cbULL
#define SSA_HPM_DUMP_PATH "ssa_hpm_context.bin"
#ifndef SSA_HPM_STRICT_EXPECTED
#define SSA_HPM_STRICT_EXPECTED 0
#endif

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

NOINLINE uint64_t leaf_hot(uint64_t x) {
    uint64_t acc = x ^ 0x123456789abcdefULL;
    for (uint64_t i = 0; i < 48; ++i) {
        acc = (acc << 3) ^ (acc >> 1) ^ (x + i * 13);
        acc += (i ^ x);
    }
    g_sink ^= acc;  
    return acc;
}

NOINLINE uint64_t leaf_cold(uint64_t x) {
    uint64_t acc = x + 0x9e3779b97f4a7c15ULL;
    for (uint64_t i = 0; i < 24; ++i) {
        acc = acc * 33 + (x ^ (i * 7 + 3));
        acc ^= (acc >> 11);
    }
    g_sink += acc; 
    return acc;
}

NOINLINE uint64_t shared(uint64_t x) {
    uint64_t a = leaf_hot(x + 1);
    uint64_t b = leaf_cold(x + 2);
    return (a ^ (b << 1)) + x;
}

NOINLINE uint64_t path_a(uint64_t x) {
    uint64_t p = shared(x);
    uint64_t q = leaf_hot(x + 3);
    return p + q + 0x11;
}

NOINLINE uint64_t path_b(uint64_t x) {
    uint64_t p = shared(x + 10);
    uint64_t q = leaf_cold(x + 20);
    return (p ^ q) + 0x22;
}

NOINLINE uint64_t recur(uint64_t n, uint64_t x) {
    uint64_t a = leaf_cold(x);

    if (n == 0) {
        uint64_t b = leaf_hot(x + 1);
        return a ^ b;
    }

    uint64_t b = shared(x + 2);
    uint64_t c = recur(n - 1, x + 3);  
    return a + b + c + n;              
}

NOINLINE uint64_t test_driver(uint64_t seed) {
    uint64_t r = 0;

    r ^= path_a(seed);        
    r ^= path_a(seed + 1);   

    r ^= path_b(seed + 2);    
    r ^= shared(seed + 3);   

    r ^= recur(2, seed + 4);  

    r ^= path_b(seed + 5);    

    return r;
}

void ssa_hpm_finish(uint64_t sc_base, uint64_t nextfree, uint64_t final_value)
    __attribute__((noreturn, noinline));

void ssa_hpm_finish(uint64_t sc_base, uint64_t nextfree, uint64_t final_value)
{
    int status = 0;
    int dump_rc = ssa_hpm_dump_snapshot(SSA_HPM_DUMP_PATH, sc_base, nextfree);

    if (dump_rc == SSA_HPM_DUMP_EOPEN) {
        int open_errno = ssa_hpm_dump_errno();
        status = 40 + ((open_errno >= 0 && open_errno < 80) ? open_errno : 0);
    } else if (dump_rc != SSA_HPM_DUMP_OK) {
        status = 30 - dump_rc;
    } else if (SSA_HPM_STRICT_EXPECTED && final_value != EXPECTED_FINAL) {
        status = 1;
    }

    _exit(status);
}

int main(void) {
    WRITE_CSR_SSC_ENABLE(1);

    volatile uint64_t en = READ_CSR_SSC_ENABLE();
    g_sink ^= en;
    if (en != 1) {
        return 2;
    }

    uint64_t out = test_driver(1);
    g_sink ^= out;

    volatile uint64_t final_value = g_sink;
    uint64_t sc_base = READ_CSR_SSC_BASE();
    uint64_t nextfree = READ_CSR_SSC_NEXTFREE();
    WRITE_CSR_SSC_ENABLE(0);
    ssa_hpm_finish(sc_base, nextfree, final_value);
}
