package freechips.rocketchip.rocket.ssahpm

import freechips.rocketchip.config.Field

object SSAHPMConsts {
  // 36MB = 36 * 1024 * 1024
  val SC_RESERVE_BYTES: BigInt = 36L * 1024 * 1024

  // 自定义 Machine CSR 建议放在 0x7C0~0x7FF 区间（Rocket 常用做法）
  val CSRs.SCCtrl = 0x7C0  // [0]=enable
  val CSRs.SCBase = 0x7C1  // SCBaseReg: 保存 main 前 SP
  val CSRs.SCArg0 = 0x7C2  // 目标地址（callee 或 return target）
  val CSRs.SCArg1 = 0x7C3  // callsite PC（可选：调试/哈希用）
  val CSRs.SCType = 0x7C4  // 0=CALL, 1=RET

  val TYPE_CALL = 0
  val TYPE_RET  = 1
}

// 让 RocketCore/Chipyard 通过 Parameter 传 SCCodeTable 基址/入口偏移
case object SCCodeTableBase extends Field[BigInt](BigInt("20000000", 16)) // 默认 0x2000_0000
case object SCCodeCallOff  extends Field[BigInt](BigInt(0x100))          // CALL 入口偏移
case object SCCodeRetOff   extends Field[BigInt](BigInt(0x200))          // RET 入口偏移
