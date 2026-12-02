#ifndef SSA_HPM_DUMP_H
#define SSA_HPM_DUMP_H

#include <stddef.h>
#include <stdint.h>

#define SSA_HPM_SYS_OPENAT 56ULL
#define SSA_HPM_SYS_CLOSE 57ULL
#define SSA_HPM_SYS_WRITE 64ULL

/* HTIF proxy syscalls use the Linux RISC-V syscall ABI, not newlib's host values. */
#define SSA_HPM_AT_FDCWD (-100LL)
#define SSA_HPM_O_WRONLY 0x1ULL
#define SSA_HPM_O_CREAT  0x40ULL
#define SSA_HPM_O_TRUNC  0x200ULL

#define SSA_HPM_DUMP_OK 0
#define SSA_HPM_DUMP_EINVAL (-1)
#define SSA_HPM_DUMP_EOPEN (-2)
#define SSA_HPM_DUMP_EWRITE_HEADER (-3)
#define SSA_HPM_DUMP_EWRITE_PAYLOAD (-4)
#define SSA_HPM_DUMP_ECLOSE (-5)

extern long htif_syscall(uint64_t, uint64_t, uint64_t, unsigned long);
extern long htif_syscall4(uint64_t, uint64_t, uint64_t, uint64_t, unsigned long);
extern long htif_syscall5(uint64_t, uint64_t, uint64_t, uint64_t, uint64_t, unsigned long);

static volatile int ssa_hpm_dump_last_errno = 0;

static inline int ssa_hpm_dump_errno(void)
{
    return ssa_hpm_dump_last_errno;
}

static inline uint64_t ssa_hpm_path_len(const char *path)
{
    const char *p = path;
    while (*p != '\0') {
        ++p;
    }
    return (uint64_t)(p - path + 1);
}

#define SSA_HPM_DUMP_VERSION 1ULL

#define SSA_HPM_STACK_BYTES 2048ULL
#define SSA_HPM_DICT_BYTES 4096ULL
#define SSA_HPM_RECORD_BYTES 128ULL
#define SSA_HPM_RECORD_NUM 1024ULL
#define SSA_HPM_RECORDS_BYTES (SSA_HPM_RECORD_BYTES * SSA_HPM_RECORD_NUM)
#define SSA_HPM_TOTAL_BYTES (SSA_HPM_STACK_BYTES + SSA_HPM_DICT_BYTES + SSA_HPM_RECORDS_BYTES)

#define SSA_HPM_HPE_VALID_OFF 0ULL
#define SSA_HPM_HPE_CALLEE_OFF 8ULL
#define SSA_HPM_HPE_PARENT_OFF 16ULL
#define SSA_HPM_HPE_NEXT_OFF 24ULL
#define SSA_HPM_HPE_CYCLE_OFF 32ULL
#define SSA_HPM_HPE_TIME_OFF 40ULL
#define SSA_HPM_HPE_INSTRET_OFF 48ULL
#define SSA_HPM_HPE_DMISS_OFF 56ULL
#define SSA_HPM_HPE_DBLOCKED_OFF 64ULL
#define SSA_HPM_HPE_DTLB_MISS_OFF 72ULL

struct ssa_hpm_dump_header {
    char magic[8];
    uint64_t version;
    uint64_t xlen;
    uint64_t sc_base;
    uint64_t region_low;
    uint64_t total_bytes;
    uint64_t stack_bytes;
    uint64_t dict_bytes;
    uint64_t hpe_records_bytes;
    uint64_t hpe_record_bytes;
    uint64_t hpe_record_num;
    uint64_t nextfree;
    uint64_t hpe_valid_off;
    uint64_t hpe_callee_off;
    uint64_t hpe_parent_off;
    uint64_t hpe_next_off;
    uint64_t hpe_cycle_off;
    uint64_t hpe_time_off;
    uint64_t hpe_instret_off;
    uint64_t hpe_dmiss_off;
    uint64_t hpe_dblocked_off;
    uint64_t hpe_dtlb_miss_off;
};

static inline int ssa_hpm_write_all(int fd, const void *buf, size_t len)
{
    const uint8_t *p = (const uint8_t *)buf;
    while (len != 0) {
        size_t chunk = len > 4096 ? 4096 : len;
        long n = htif_syscall((uint64_t)fd, (uintptr_t)p, (uint64_t)chunk, SSA_HPM_SYS_WRITE);
        if (n <= 0) {
            return -1;
        }
        p += (size_t)n;
        len -= (size_t)n;
    }
    return 0;
}

static inline int ssa_hpm_open_output(const char *path)
{
    uint64_t flags = SSA_HPM_O_WRONLY | SSA_HPM_O_CREAT | SSA_HPM_O_TRUNC;
    uint64_t mode = 0644ULL;

    ssa_hpm_dump_last_errno = 0;
    long fd = htif_syscall5(
        (uint64_t)SSA_HPM_AT_FDCWD,
        (uintptr_t)path,
        ssa_hpm_path_len(path),
        flags,
        mode,
        SSA_HPM_SYS_OPENAT
    );
    if (fd < 0) {
        ssa_hpm_dump_last_errno = (int)-fd;
    }
    return (int)fd;
}

static inline int ssa_hpm_dump_snapshot(const char *path, uint64_t sc_base, uint64_t nextfree)
{
    if (sc_base == 0 || nextfree == 0 || nextfree > (SSA_HPM_RECORD_NUM + 1ULL)) {
        return SSA_HPM_DUMP_EINVAL;
    }

    struct ssa_hpm_dump_header hdr = {
        .magic = {'S', 'S', 'A', 'H', 'P', 'M', 'D', '1'},
        .version = SSA_HPM_DUMP_VERSION,
        .xlen = 64,
        .sc_base = sc_base,
        .region_low = sc_base - SSA_HPM_TOTAL_BYTES,
        .total_bytes = SSA_HPM_TOTAL_BYTES,
        .stack_bytes = SSA_HPM_STACK_BYTES,
        .dict_bytes = SSA_HPM_DICT_BYTES,
        .hpe_records_bytes = SSA_HPM_RECORDS_BYTES,
        .hpe_record_bytes = SSA_HPM_RECORD_BYTES,
        .hpe_record_num = SSA_HPM_RECORD_NUM,
        .nextfree = nextfree,
        .hpe_valid_off = SSA_HPM_HPE_VALID_OFF,
        .hpe_callee_off = SSA_HPM_HPE_CALLEE_OFF,
        .hpe_parent_off = SSA_HPM_HPE_PARENT_OFF,
        .hpe_next_off = SSA_HPM_HPE_NEXT_OFF,
        .hpe_cycle_off = SSA_HPM_HPE_CYCLE_OFF,
        .hpe_time_off = SSA_HPM_HPE_TIME_OFF,
        .hpe_instret_off = SSA_HPM_HPE_INSTRET_OFF,
        .hpe_dmiss_off = SSA_HPM_HPE_DMISS_OFF,
        .hpe_dblocked_off = SSA_HPM_HPE_DBLOCKED_OFF,
        .hpe_dtlb_miss_off = SSA_HPM_HPE_DTLB_MISS_OFF,
    };

    int fd = ssa_hpm_open_output(path);
    if (fd < 0) {
        return SSA_HPM_DUMP_EOPEN;
    }

    int rc = ssa_hpm_write_all(fd, &hdr, sizeof(hdr));
    if (rc == 0) {
        rc = ssa_hpm_write_all(fd, (const void *)(uintptr_t)hdr.region_low, (size_t)hdr.total_bytes);
        if (rc != 0) {
            rc = SSA_HPM_DUMP_EWRITE_PAYLOAD;
        }
    } else {
        rc = SSA_HPM_DUMP_EWRITE_HEADER;
    }

    if (htif_syscall((uint64_t)fd, 0, 0, SSA_HPM_SYS_CLOSE) != 0 && rc == 0) {
        rc = SSA_HPM_DUMP_ECLOSE;
    }
    return rc;
}

#endif
