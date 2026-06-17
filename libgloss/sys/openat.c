#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include "syscall.h"

#define HTIF_AT_FDCWD (-100LL)
#define HTIF_O_WRONLY 0x1
#define HTIF_O_RDWR 0x2
#define HTIF_O_CREAT 0x40
#define HTIF_O_EXCL 0x80
#define HTIF_O_TRUNC 0x200
#define HTIF_O_APPEND 0x400

#ifndef AT_FDCWD
#define AT_FDCWD (-2)
#endif

static uint64_t htif_path_len(const char *name)
{
    const char *p = name;
    while (*p != '\0') {
        ++p;
    }
    return (uint64_t)(p - name + 1);
}

static int htif_open_flags(int flags)
{
    int out = 0;

#ifdef O_ACCMODE
    switch (flags & O_ACCMODE) {
    case O_WRONLY:
        out |= HTIF_O_WRONLY;
        break;
    case O_RDWR:
        out |= HTIF_O_RDWR;
        break;
    default:
        break;
    }
#else
    if (flags & O_RDWR) {
        out |= HTIF_O_RDWR;
    } else if (flags & O_WRONLY) {
        out |= HTIF_O_WRONLY;
    }
#endif

    if (flags & O_CREAT) {
        out |= HTIF_O_CREAT;
    }
    if (flags & O_EXCL) {
        out |= HTIF_O_EXCL;
    }
    if (flags & O_TRUNC) {
        out |= HTIF_O_TRUNC;
    }
    if (flags & O_APPEND) {
        out |= HTIF_O_APPEND;
    }

    return out;
}

int _openat(int dirfd, const char *name, int flags, int mode)
{
    uint64_t htif_dirfd = (dirfd == AT_FDCWD) ? (uint64_t)HTIF_AT_FDCWD : (uint64_t)dirfd;
    long ret = SYSCALL5(SYS_openat, htif_dirfd, (uintptr_t)name, htif_path_len(name),
                        (uint64_t)htif_open_flags(flags), (uint64_t)(unsigned int)mode);
    if (ret < 0) {
        errno = (int)-ret;
        return -1;
    }
    return (int)ret;
}
