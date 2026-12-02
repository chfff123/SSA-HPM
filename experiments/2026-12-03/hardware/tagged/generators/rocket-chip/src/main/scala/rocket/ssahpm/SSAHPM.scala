package freechips.rocketchip.rocket.ssahpm

object SSAHPMConsts {
  val ENABLE_FINAL_HPE_DUMP: Boolean = true

  // ===== SCBase / SCCodeTable 基本参数 =====

  // ===== 自定义 CSR 地址 =====
val CSR_SSC_ENABLE = 0x7EF
val CSR_SSC_CTRL = 0x7F0
val CSR_SSC_BASE = 0x7F1
val CSR_SSC_ARG0 = 0x7F2
val CSR_SSC_ARG1 = 0x7F3
val CSR_SSC_TYPE = 0x7F4
val CSR_SSC_ARG2 = 0x7F5

val CSR_SSC_SNAP_CYCLE   = 0x7F6
val CSR_SSC_SNAP_TIME    = 0x7F7
val CSR_SSC_SNAP_INSTRET = 0x7F8

val CSR_SSC_DELTA_CYCLE   = 0x7F9
val CSR_SSC_DELTA_TIME    = 0x7FA
val CSR_SSC_DELTA_INSTRET = 0x7FB
val CSR_SSC_CUR_TIME = 0x7FC

//data-flow counters
val CSR_SSC_CUR_DMISS        = 0x7D0
val CSR_SSC_CUR_DBLOCKED     = 0x7D1
val CSR_SSC_CUR_DTLB_MISS    = 0x7D2

val CSR_SSC_SNAP_DMISS       = 0x7D3
val CSR_SSC_SNAP_DBLOCKED    = 0x7D4
val CSR_SSC_SNAP_DTLB_MISS   = 0x7D5

val CSR_SSC_DELTA_DMISS      = 0x7D6
val CSR_SSC_DELTA_DBLOCKED   = 0x7D7
val CSR_SSC_DELTA_DTLB_MISS  = 0x7D8
// end

val CSR_SSC_BUCKET     = 0x7FD
val CSR_SSC_LOOKUP_HIT = 0x7FE
val CSR_SSC_LOOKUP_ID  = 0x7FF
val CSR_SSC_CURSC    = 0x7E8
val CSR_SSC_STACK_SP = 0x7E9
val CSR_SSC_NEXTFREE = 0x7EA
// ABI extension: aligned v1 keys retain their value. Key bit 45 stores byte PC bit 1.
val CSR_SSC_RESUME_PC = 0x7EB
val CSR_SSC_ARENA_TOP = 0x7EC
val CSR_SSC_STATUS = 0x7ED
// ROM-only readout of a deferred parent/child accumulator bank.
val CSR_EDGE_ID = 0x7D9
val CSR_EDGE_CYCLE = 0x7DA
val CSR_EDGE_INSTRET = 0x7DB
val CSR_EDGE_DMISS = 0x7DC
val CSR_EDGE_DBLOCKED = 0x7DD
val CSR_EDGE_DTLB_MISS = 0x7DE
val CSR_EDGE_PENDING = 0x7DF
val CSR_MEMO_CHILD = 0x7E7
val DEPTH_MEMO_ENTRIES = 4
val SC_CTRL_SPILL_PARENT = 10
val SC_CTRL_SPILL_CHILD = 11
val SC_CTRL_SPILL_DONE = 12
// Every physical input can advance by at most one per ungated clock on Rocket.
val EDGE_ACCUMULATOR_BITS = 16
val SC_CTRL_FAIL_STACK = 6
val SC_CTRL_FAIL_RECORD = 7
val SC_CTRL_FAIL_CHAIN = 8
val SC_CTRL_FAIL_LINK = 9
val SC_CTRL_NONE      = 0
val SC_CTRL_CREATE    = 1
val SC_CTRL_LOOKUP    = 2
val SC_CTRL_ENTER_HIT = 3
val SC_CTRL_RECORD_COMMIT = 4
val SC_CTRL_SESSION_END   = 5
val SC_ENABLE_OFF = 0
val SC_ENABLE_ON  = 1

val SC_TYPE_NONE    = 0
val SC_TYPE_CALL    = 1
val SC_TYPE_RET     = 2
val SC_TYPE_RET_TOP = 3

  val SC_STACK_DEPTH: Int = 256
  val HPE_ID_WIDTH: Int = 18

  val SC_DICT_NUM_BUCKETS: Int = 1024
  val SC_DICT_BUCKET_BYTES: Int = 4
  val SC_DICT_BYTES: BigInt =
    BigInt(SC_DICT_NUM_BUCKETS) * BigInt(SC_DICT_BUCKET_BYTES)

  val HPE_COUNTER_NUM: Int = 6
  val RESERVED_COUNTER_NUM: Int = 4
  val HPE_RECORD_BYTES: Int = 128

  val HPE_RECORD_NUM: Int = 1024
  val HPE_RECORDS_BYTES: BigInt =
    BigInt(HPE_RECORD_NUM) * BigInt(HPE_RECORD_BYTES)

  val SC_STACK_ENTRY_BYTES: Int = 8
  val SC_STACK_BYTES: BigInt =
    BigInt(SC_STACK_DEPTH) * BigInt(SC_STACK_ENTRY_BYTES)

  // 软件上下文区内部布局：高地址 -> 低地址
// SCBaseReg 保存的是原始 sp，也就是这块区域的高地址端。
// 下面这些 *_OFF 表示：从 SCBaseReg 开始，向低地址方向量下去的“距离偏移”。
val SC_STACK_OFF: BigInt = 0
val SC_DICT_OFF: BigInt = SC_STACK_BYTES
val HPE_RECORDS_OFF: BigInt = SC_STACK_BYTES + SC_DICT_BYTES

val SC_STACK_ENTRY_BYTES_ACTUAL: Int = 8
val SC_DICT_HEAD_BYTES_ACTUAL: Int = 4
val HPE_RECORD_BYTES_ACTUAL: Int = 128

// ===== SCStack entry 布局 =====
// 文档要求：1 个 64-bit entry
//   [17:0]   ParentSC
//   [63:18]  CalleeAddr(去掉低 2 位后的 46 bit)
val SC_STACK_ENTRY_OFF: Int = 0

val SC_STACK_PARENT_BITS: Int = 18
val SC_STACK_CALLEE_BITS: Int = 46

val SC_STACK_PARENT_SHIFT: Int = 0
val SC_STACK_CALLEE_SHIFT: Int = 18

val SC_STACK_PARENT_EXTRACT_LEFT_SHIFT: Int = 46
val SC_STACK_PARENT_EXTRACT_RIGHT_SHIFT: Int = 46

// ===== SCDict head 布局 =====
val SC_DICT_HEAD_OFF: Int = 0

// ===== HPERecord 布局（当前阶段与硬件内部 meta/counter 结构对齐）=====
val HPE_VALID_OFF: Int             = 0
val HPE_CALLEE_OFF: Int            = 8
val HPE_PARENT_OFF: Int            = 16
val HPE_NEXT_OFF: Int              = 24
val HPE_CYCLE_OFF: Int             = 32
val HPE_TIME_OFF: Int              = 40
val HPE_INSTRET_OFF: Int           = 48

val HPE_DMISS_OFF: Int             = 56
val HPE_DBLOCKED_OFF: Int          = 64
val HPE_DTLB_MISS_OFF: Int         = 72

val HPE_META_BYTES_ACTUAL: Int     = 32
val HPE_COUNTER_AREA_BYTES: Int    = 48

val SC_TOTAL_BYTES: BigInt = SC_STACK_BYTES + SC_DICT_BYTES + HPE_RECORDS_BYTES
val SC_REGION_LOW_OFF: BigInt = SC_TOTAL_BYTES
val SC_RESERVE_BYTES: BigInt = SC_TOTAL_BYTES

  // 按实际 stack/dict/HPE record 表大小预留，不再固定预留 36MB。
  //val SC_RESERVE_BYTES: BigInt = 36L * 1024 * 1024
val SC_MAX_CHAIN_WALK: Int = 8
  require(SC_TOTAL_BYTES <= SC_RESERVE_BYTES)

  // ===== SCCodeTable 地址参数（后续可再调整）=====
  val SC_CODE_TABLE_BASE: BigInt = 0x38000000L
  val SC_CODE_TABLE_SIZE: BigInt = 0x00001000L  // 4KB

  // ===== SCCodeTable 内部函数入口偏移 =====
  val SC_FUNC_HASH_OFF:   BigInt = 0x000
  val SC_FUNC_LOOKUP_OFF: BigInt = 0x300
  val SC_FUNC_CREATE_OFF: BigInt = 0x600
  val SC_FUNC_RECORD_OFF: BigInt = 0x900
  val SC_FUNC_SPILL_OFF:  BigInt = 0xC00

  val SC_FUNC_HASH_ADDR:   BigInt = SC_CODE_TABLE_BASE + SC_FUNC_HASH_OFF
  val SC_FUNC_LOOKUP_ADDR: BigInt = SC_CODE_TABLE_BASE + SC_FUNC_LOOKUP_OFF
  val SC_FUNC_CREATE_ADDR: BigInt = SC_CODE_TABLE_BASE + SC_FUNC_CREATE_OFF
  val SC_FUNC_RECORD_ADDR: BigInt = SC_CODE_TABLE_BASE + SC_FUNC_RECORD_OFF

val SC_CT_TARGET_REG   = 5
val SC_CT_TMP0_REG     = 6
val SC_CT_TMP1_REG     = 7
val SC_CT_BASE_REG     = 28
val SC_CT_BUCKET_REG   = 29
val SC_CT_LOOKUP_ID_REG= 30
val SC_STACK_SLOT_SHIFT = 3   // 8B
val SC_DICT_HEAD_SHIFT  = 2   // 4B
val HPE_RECORD_SHIFT    = 7   // 128B
}
