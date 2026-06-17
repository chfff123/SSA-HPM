#include <stdio.h>

int foo(int x) {
    return x + 1;
}

int call(int x) {
    return foo(x);
}

int main() {
    int a = 0;
    int b = foo(a);
    for (int i = 0; i < 3; i++) {
        b += call(i);
    }
    printf("b=%d", b);
    return 0;
}
