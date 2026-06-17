#include <errno.h>
#include "syscall.h"

int _close(int file)
{
    long ret = SYSCALL1(SYS_close, file);
    if (ret < 0) {
        errno = (int)-ret;
        return -1;
    }
    return (int)ret;
}
