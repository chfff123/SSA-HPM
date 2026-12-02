#include "picojpeg_test.c"
__attribute__((noinline)) int ssa_run_workload(int n) { return benchmark_body(n); }
