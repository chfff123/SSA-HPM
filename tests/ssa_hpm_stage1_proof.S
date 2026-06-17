.section .text.init
    .globl _start
    .option norvc

    .equ CSR_SSC_CURSC,      0x7E8
    .equ CSR_SSC_STACK_SP,   0x7E9
    .equ CSR_SSC_NEXTFREE,   0x7EA

    .equ SC_STACK_BYTES,     0x800
    .equ SC_DICT_BYTES,      0x1000
    .equ HPE_RECORD_BYTES,   0x80

    .equ HPE_VALID_OFF,      0
    .equ HPE_CALLEE_OFF,     8
    .equ HPE_PARENT_OFF,     16
    .equ HPE_NEXT_OFF,       24
    .equ HPE_CYCLE_OFF,      32
    .equ HPE_TIME_OFF,       40
    .equ HPE_INSTRET_OFF,    48

    .equ EXPECT_NEXTFREE,    10
    .equ EXPECT_ID_TOP,      1
    .equ EXPECT_ID_A,        2
    .equ EXPECT_ID_C_A,      3
    .equ EXPECT_ID_D_A,      4
    .equ EXPECT_ID_B,        5
    .equ EXPECT_ID_C_B,      6
    .equ EXPECT_ID_D_B,      7
    .equ EXPECT_ID_COL1,     8
    .equ EXPECT_ID_COL2,     9

    /*
     * ===== 宏：地址/查找/记录校验 =====
     */

    .macro LABEL_TO_CA rd, lbl
        la   \rd, \lbl
        srli \rd, \rd, 2
    .endm

    .macro CHECK_LOOKUP parent, lbl, expid, fail_lbl
        li   a0, \parent
        LABEL_TO_CA a1, \lbl
        call lookup_ctx
        li   t0, \expid
        bne  a0, t0, \fail_lbl
    .endm

    .macro CHECK_HPE rid, parent, lbl, fail_lbl
        li   a0, \rid
        call hpe_addr_from_id

        ld   t0, HPE_VALID_OFF(a0)
        beqz t0, \fail_lbl

        ld   t0, HPE_CALLEE_OFF(a0)
        LABEL_TO_CA t1, \lbl
        bne  t0, t1, \fail_lbl

        ld   t0, HPE_PARENT_OFF(a0)
        li   t1, \parent
        bne  t0, t1, \fail_lbl

        ld   t0, HPE_CYCLE_OFF(a0)
        beqz t0, \fail_lbl

        ld   t0, HPE_TIME_OFF(a0)
        beqz t0, \fail_lbl

        ld   t0, HPE_INSTRET_OFF(a0)
        beqz t0, \fail_lbl
    .endm

    .macro CHECK_PACKED_SLOT slot_idx, parent_id, lbl, fail_lbl
        la   t0, __stack_top
        li   t1, \slot_idx
        slli t1, t1, 3          /* slot_idx * 8 */
        sub  t0, t0, t1
        ld   t2, 0(t0)

        LABEL_TO_CA t3, \lbl
        slli t3, t3, 18         /* [63:18] = callee */
        li   t4, \parent_id
        add  t3, t3, t4         /* [17:0] = parent */

        bne  t2, t3, \fail_lbl
    .endm

    .macro LOAD_INSTRET rid, rd
        li   a0, \rid
        call hpe_addr_from_id
        ld   \rd, HPE_INSTRET_OFF(a0)
    .endm

/*
 * ============================================================
 * 程序入口
 * 不写任何 SSA-HPM 自定义 CSR
 * ============================================================
 */
_start:
    la   sp, __stack_top

    /* 清零几个可见寄存器，便于波形/日志观察 */
    li   s0, 0
    li   s1, 0
    li   s2, 0
    li   s3, 0

    /* 仅这一条 call 触发第一轮透明 session */
    call TOP

    /* TOP 返回后，session 应已经结束并 restore。
       这里用 jump 而不是 call，避免再产生新的顶层 call 语义。 */
    j    POSTCHECK

/*
 * ============================================================
 * 工作负载：TOP / A / B / C / D / COL1 / COL2
 * 这部分不使用任何自定义 CSR
 * ============================================================
 */
TOP:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   s0, 0(sp)

    /* 顶层一些固定指令，保证 TOP 自身 instret 非零 */
    addi s0, s0, 1
    addi s0, s0, 2
    addi s0, s0, 3
    addi s0, s0, 4

    call A
    call A
    call B
    call COL1
    call COL2

    addi s0, s0, 5
    addi s0, s0, 6
    addi s0, s0, 7
    addi s0, s0, 8

    ld   s0, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

A:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   s1, 0(sp)

    addi s1, s1, 11
    addi s1, s1, 12
    addi s1, s1, 13
    addi s1, s1, 14

    call C
    call C

    addi s1, s1, 15
    addi s1, s1, 16
    addi s1, s1, 17
    addi s1, s1, 18

    ld   s1, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

B:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   s2, 0(sp)

    addi s2, s2, 21
    addi s2, s2, 22
    addi s2, s2, 23
    addi s2, s2, 24

    call C

    addi s2, s2, 25
    addi s2, s2, 26
    addi s2, s2, 27
    addi s2, s2, 28

    ld   s2, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

C:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   s3, 0(sp)

    addi s3, s3, 31
    addi s3, s3, 32
    addi s3, s3, 33
    addi s3, s3, 34

    call D

    addi s3, s3, 35
    addi s3, s3, 36
    addi s3, s3, 37
    addi s3, s3, 38

    ld   s3, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

D:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   t0, 0(sp)

    addi t0, t0, 41
    addi t0, t0, 42
    addi t0, t0, 43
    addi t0, t0, 44
    addi t0, t0, 45
    addi t0, t0, 46
    addi t0, t0, 47
    addi t0, t0, 48

    ld   t0, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

    /*
     * COL1 / COL2 用来构造同 bucket 冲突
     * 对当前实现的 1024-bucket 哈希表，若两函数入口地址相差 4096B，
     * 则它们的 callee(word-address) 相差 1024，低 10 bit 相同，
     * 在当前 hash 下可稳定构造同 bucket。
     */
    .align 12
COL1:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   t1, 0(sp)

    addi t1, t1, 51
    addi t1, t1, 52
    addi t1, t1, 53
    addi t1, t1, 54

    ld   t1, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

    /* 让 COL2 的起始地址 = COL1 + 4096 */
    .space 4096 - (. - COL1)

COL2:
    addi sp, sp, -16
    sd   ra, 8(sp)
    sd   t2, 0(sp)

    addi t2, t2, 61
    addi t2, t2, 62
    addi t2, t2, 63
    addi t2, t2, 64

    ld   t2, 0(sp)
    ld   ra, 8(sp)
    addi sp, sp, 16
    ret

/*
 * ============================================================
 * POSTCHECK
 * 这里开始是验证 harness，不属于“透明工作负载”本身
 * ============================================================
 */
POSTCHECK:
    /*
     * 1) session 结束态检查
     * CURSC == 0
     * STACK_SP == 0
     * NEXTFREE == 10
     */
    csrr t0, CSR_SSC_CURSC
    bnez t0, fail_01

    csrr t0, CSR_SSC_STACK_SP
    bnez t0, fail_02

    csrr t0, CSR_SSC_NEXTFREE
    li   t1, EXPECT_NEXTFREE
    bne  t0, t1, fail_03

    /*
     * 2) SCStack packed 8B entry 检查
     * slot1 应保留 <parent=0, callee=TOP>
     * slot2 应保留 <parent=1, callee=COL2>
     */
    CHECK_PACKED_SLOT 1, 0, TOP,  fail_04
    CHECK_PACKED_SLOT 2, 1, COL2, fail_05

    /*
     * 3) software lookup 检查
     * 证明 key = <ParentSC, CalleeAddr> 且 hit/reuse 正常
     */
    CHECK_LOOKUP 0, TOP,  EXPECT_ID_TOP,  fail_06
    CHECK_LOOKUP 1, A,    EXPECT_ID_A,    fail_07
    CHECK_LOOKUP 2, C,    EXPECT_ID_C_A,  fail_08
    CHECK_LOOKUP 3, D,    EXPECT_ID_D_A,  fail_09
    CHECK_LOOKUP 1, B,    EXPECT_ID_B,    fail_10
    CHECK_LOOKUP 5, C,    EXPECT_ID_C_B,  fail_11
    CHECK_LOOKUP 6, D,    EXPECT_ID_D_B,  fail_12
    CHECK_LOOKUP 1, COL1, EXPECT_ID_COL1, fail_13
    CHECK_LOOKUP 1, COL2, EXPECT_ID_COL2, fail_14

    /*
     * 4) HPERecords 字段/计数器检查
     */
    CHECK_HPE EXPECT_ID_TOP,  0, TOP,  fail_15
    CHECK_HPE EXPECT_ID_A,    1, A,    fail_16
    CHECK_HPE EXPECT_ID_C_A,  2, C,    fail_17
    CHECK_HPE EXPECT_ID_D_A,  3, D,    fail_18
    CHECK_HPE EXPECT_ID_B,    1, B,    fail_19
    CHECK_HPE EXPECT_ID_C_B,  5, C,    fail_20
    CHECK_HPE EXPECT_ID_D_B,  6, D,    fail_21
    CHECK_HPE EXPECT_ID_COL1, 1, COL1, fail_22
    CHECK_HPE EXPECT_ID_COL2, 1, COL2, fail_23

    /*
     * 5) 重复命中累加检查
     * A/C/D 路径出现次数 > B/C/D(B) 路径
     * 用 instret 做严格比较最稳
     */
    LOAD_INSTRET EXPECT_ID_A,   t0
    LOAD_INSTRET EXPECT_ID_B,   t1
    bgeu t0, t1, 1f
    j    fail_24
1:
    LOAD_INSTRET EXPECT_ID_C_A, t0
    LOAD_INSTRET EXPECT_ID_C_B, t1
    bgeu t0, t1, 2f
    j    fail_25
2:
    LOAD_INSTRET EXPECT_ID_D_A, t0
    LOAD_INSTRET EXPECT_ID_D_B, t1
    bgeu t0, t1, 3f
    j    fail_26
3:

    /*
     * 6) collision bucket 检查
     * bucket(<1,COL1>) == bucket(<1,COL2>)
     * 且不与其余 7 个唯一上下文 bucket 重合
     */
    li   a0, 1
    LABEL_TO_CA a1, COL1
    call hash_bucket
    mv   s0, a0                /* 保存 collision bucket */

    li   a0, 1
    LABEL_TO_CA a1, COL2
    call hash_bucket
    bne  a0, s0, fail_27

    li   a0, 0
    LABEL_TO_CA a1, TOP
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 1
    LABEL_TO_CA a1, A
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 2
    LABEL_TO_CA a1, C
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 3
    LABEL_TO_CA a1, D
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 1
    LABEL_TO_CA a1, B
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 5
    LABEL_TO_CA a1, C
    call hash_bucket
    beq  a0, s0, fail_28

    li   a0, 6
    LABEL_TO_CA a1, D
    call hash_bucket
    beq  a0, s0, fail_28

    /*
     * 7) collision chain 结构检查
     * 因为 bucket 唯一只被 COL1/COL2 占用，所以：
     * head == id8, id8.next == id9, id9.next == 0
     */
    mv   a0, s0
    call dict_head_addr_from_bucket
    lw   t0, 0(a0)
    li   t1, EXPECT_ID_COL1
    bne  t0, t1, fail_29

    li   a0, EXPECT_ID_COL1
    call hpe_addr_from_id
    ld   t0, HPE_NEXT_OFF(a0)
    li   t1, EXPECT_ID_COL2
    bne  t0, t1, fail_30

    li   a0, EXPECT_ID_COL2
    call hpe_addr_from_id
    ld   t0, HPE_NEXT_OFF(a0)
    bnez t0, fail_31

    /*
     * 全部通过
     */
    j    pass

/*
 * ============================================================
 * helper: hash_bucket(parent, callee_wordaddr)
 * 输入: a0 = parent id, a1 = callee(word addr)
 * 输出: a0 = bucket
 * 与当前 SCCodeTable HASH 段保持一致
 * ============================================================
 */
hash_bucket:
    xor  t0, a0, a1
    srli t1, a1, 18
    xor  t0, t0, t1
    srli t1, a1, 36
    add  t0, t0, t1
    li   t1, 1023
    and  a0, t0, t1
    ret

/*
 * ============================================================
 * helper: dict_head_addr_from_bucket(bucket)
 * 输入: a0 = bucket
 * 输出: a0 = &dict_head[bucket]
 * ============================================================
 */
dict_head_addr_from_bucket:
    la   t0, __stack_top
    li   t1, SC_STACK_BYTES
    sub  t0, t0, t1            /* dictHigh */
    addi t2, a0, 1
    slli t2, t2, 2
    sub  a0, t0, t2
    ret

/*
 * ============================================================
 * helper: hpe_addr_from_id(id)
 * 输入: a0 = HPE id
 * 输出: a0 = HPE base addr
 * ============================================================
 */
hpe_addr_from_id:
    la   t0, __stack_top
    li   t1, (SC_STACK_BYTES + SC_DICT_BYTES)
    sub  t0, t0, t1            /* hpeHigh */
    slli t2, a0, 7             /* id * 128 */
    sub  a0, t0, t2
    ret

/*
 * ============================================================
 * helper: lookup_ctx(parent, callee_wordaddr)
 * 输入: a0 = parent id, a1 = callee(word addr)
 * 输出: a0 = found id, or 0
 * 与当前 SCCodeTable LOOKUP 语义保持一致
 * ============================================================
 */
lookup_ctx:
    addi sp, sp, -32
    sd   ra, 24(sp)
    sd   s1, 16(sp)
    sd   s2, 8(sp)
    sd   s3, 0(sp)

    mv   s1, a0                /* parent */
    mv   s2, a1                /* callee */

    mv   a0, s1
    mv   a1, s2
    call hash_bucket
    mv   s3, a0                /* bucket */

    mv   a0, s3
    call dict_head_addr_from_bucket
    lw   t3, 0(a0)             /* id = head */

1:
    beqz t3, 3f

    mv   a0, t3
    call hpe_addr_from_id

    ld   t0, HPE_PARENT_OFF(a0)
    bne  t0, s1, 2f

    ld   t0, HPE_CALLEE_OFF(a0)
    bne  t0, s2, 2f

    mv   a0, t3
    j    4f

2:
    ld   t3, HPE_NEXT_OFF(a0)
    j    1b

3:
    li   a0, 0

4:
    ld   s3, 0(sp)
    ld   s2, 8(sp)
    ld   s1, 16(sp)
    ld   ra, 24(sp)
    addi sp, sp, 32
    ret

/*
 * ============================================================
 * pass / fail 标签
 * 这些标签地址不同，便于答辩时用 commit PC 直接说明通过/失败点
 * ============================================================
 */
pass:
    j pass

fail_01:  j fail_01
fail_02:  j fail_02
fail_03:  j fail_03
fail_04:  j fail_04
fail_05:  j fail_05
fail_06:  j fail_06
fail_07:  j fail_07
fail_08:  j fail_08
fail_09:  j fail_09
fail_10:  j fail_10
fail_11:  j fail_11
fail_12:  j fail_12
fail_13:  j fail_13
fail_14:  j fail_14
fail_15:  j fail_15
fail_16:  j fail_16
fail_17:  j fail_17
fail_18:  j fail_18
fail_19:  j fail_19
fail_20:  j fail_20
fail_21:  j fail_21
fail_22:  j fail_22
fail_23:  j fail_23
fail_24:  j fail_24
fail_25:  j fail_25
fail_26:  j fail_26
fail_27:  j fail_27
fail_28:  j fail_28
fail_29:  j fail_29
fail_30:  j fail_30
fail_31:  j fail_31

    .section .tohost,"aw",@progbits
    .align 6
    .globl tohost
tohost:
    .dword 0
    .globl fromhost
fromhost:
    .dword 0