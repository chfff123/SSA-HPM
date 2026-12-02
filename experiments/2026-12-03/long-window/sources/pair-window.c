#include <stdint.h>
#include "ssa_hpm_dump.h"
extern int ssa_run_workload(int);
extern void initialise_benchmark(void);
extern int verify_benchmark(int);
extern unsigned sw_contexts(void);
extern void sw_enable(unsigned);
extern void sw_row(unsigned,uint64_t *);
extern void _exit(int) __attribute__((noreturn));
volatile uint32_t method __attribute__((used,section(".paircfg"))) = 0;
__attribute__((noinline,noreturn))
void pair_finish(unsigned m, uint64_t cycles, uint64_t retired, int result, uint64_t base, unsigned count) {
    unsigned pass=verify_benchmark(result);
    int fd=ssa_hpm_open_output("profile.bin");
    if(fd<0) _exit(8);
    uint64_t header[]={0x5353415041495232ULL,m,cycles,retired,(uint64_t)result,pass,count};
    int bad=ssa_hpm_write_all(fd,header,sizeof(header));
    for(unsigned i=1;i<=count && !bad;++i) {
        uint64_t row[8];
        if(m==2) sw_row(i,row);
        else {
            volatile uint64_t *rec=(volatile uint64_t *)(uintptr_t)(base-SSA_HPM_STACK_BYTES-SSA_HPM_DICT_BYTES-i*SSA_HPM_RECORD_BYTES);
            if(rec[0]!=1) _exit(9);
            row[0]=rec[2]; row[1]=rec[1]<<2;
            for(unsigned j=0;j<6;++j) row[2+j]=rec[4+j];
        }
        bad=ssa_hpm_write_all(fd,row,sizeof(row));
    }
    if(htif_syscall((uint64_t)fd,0,0,SSA_HPM_SYS_CLOSE)!=0 || bad) _exit(10);
    _exit(pass==1 ? 0 : 11);
}
struct window_config {
    uint32_t mode;
    uint32_t repetitions;
};

static struct window_config read_window_config(void) {
    const char path[] = "bt.cfg";
    struct window_config cfg = { 0, 0 };
    long fd = htif_syscall5((uint64_t)SSA_HPM_AT_FDCWD, (uintptr_t)path,
                             ssa_hpm_path_len(path), 0, 0, SSA_HPM_SYS_OPENAT);
    if (fd < 0) _exit(14);
    long n = htif_syscall(fd, (uintptr_t)&cfg, sizeof(cfg), 63);
    if (htif_syscall(fd, 0, 0, SSA_HPM_SYS_CLOSE) != 0 ||
        n != sizeof(cfg) || cfg.mode > 1 || !cfg.repetitions || cfg.repetitions > 100000) _exit(14);
    return cfg;
}
int main(void) {
    initialise_benchmark();
    struct window_config cfg = read_window_config();
    uint32_t m = cfg.mode;
    if(m==2) sw_enable(1);
    if(m==1) __asm__ volatile("csrwi 0x7ef,1":::"memory");
    uint64_t t0,i0,t1,i1,base=0,next=0;
    __asm__ volatile("rdcycle %0\n\trdinstret %1":"=&r"(t0),"=&r"(i0)::"memory");
    int val=ssa_run_workload((int)cfg.repetitions);
    __asm__ volatile("rdinstret %0\n\trdcycle %1":"=&r"(i1),"=&r"(t1)::"memory");
    unsigned n=0;
    if(m==1) {
        __asm__ volatile("csrr %0,0x7f1\n\tcsrr %1,0x7ea\n\tcsrwi 0x7ef,0":"=&r"(base),"=&r"(next)::"memory");
        if(next<2 || next>SSA_HPM_RECORD_NUM+1) _exit(7);
        n=next-1;
    } else if(m==2) { sw_enable(0); n=sw_contexts(); }
    pair_finish(m,t1-t0,i1-i0,val,base,n);
}
