#include <stdint.h>
#include <stddef.h>

typedef struct { uint64_t cycle, time, instret, dmiss, dblocked, dtlb; } Counts;
typedef struct { uint64_t parent; void *function; Counts total; } Context;
/* The bucket points into an append-only calling-context tree. Zero is the root sentinel. */
static Context records[1025];
static unsigned heads[1024], next[1025], active;
void sw_enable(unsigned state) { active=state; }
static unsigned current, allocated;
static Counts start;
static inline __attribute__((always_inline)) Counts sample(void)
{
    Counts a;
    __asm__ volatile ("rdcycle %0\n\trdinstret %1\n\tcsrr %2,0x7d0\n\tcsrr %3,0x7d1\n\tcsrr %4,0x7d2"
        : "=&r"(a.cycle),"=&r"(a.instret),"=&r"(a.dmiss),"=&r"(a.dblocked),"=&r"(a.dtlb) : : "memory");
    a.time = a.cycle;
    return a;
}
static inline __attribute__((always_inline)) void charge(Counts end)
{
    Counts *sum = &records[current].total;
    sum->cycle += end.cycle - start.cycle;
    sum->time += end.time - start.time;
    sum->instret += end.instret - start.instret;
    sum->dmiss += end.dmiss - start.dmiss;
    sum->dblocked += end.dblocked - start.dblocked;
    sum->dtlb += end.dtlb - start.dtlb;
}
void __cyg_profile_func_enter(void *function, void *caller)
{
    (void)caller;
    if (!active) return;
    Counts end = sample();
    if (current) charge(end);
    uintptr_t pc = (uintptr_t)function >> 2;
    unsigned bucket = ((pc ^ (pc >> 18) ^ current) + (pc >> 36)) & 1023;
    unsigned id = heads[bucket];
    while (id && (records[id].parent != current || records[id].function != function))
        id = next[id];
    if (!id) {
        if (allocated >= 1024) __builtin_trap();
        id = ++allocated;
        next[id] = heads[bucket];
        heads[bucket] = id;
        records[id].parent = current;
        records[id].function = function;
    }
    current = id;
    start = sample();
}
void __cyg_profile_func_exit(void *function, void *caller)
{
    (void)function; (void)caller;
    if (!active) return;
    Counts end = sample();
    charge(end);
    current = records[current].parent;
    start = sample();
}
unsigned sw_contexts(void) { return allocated; }
uint64_t sw_instret(void) { return records[1].total.instret + records[2].total.instret; }

void sw_row(unsigned id, uint64_t *out) {
    const Context *r = &records[id];
    out[0] = r->parent;
    out[1] = (uintptr_t)r->function;
    out[2] = r->total.cycle;
    out[3] = r->total.time;
    out[4] = r->total.instret;
    out[5] = r->total.dmiss;
    out[6] = r->total.dblocked;
    out[7] = r->total.dtlb;
}
