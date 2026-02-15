package freechips.rocketchip.rocket.ssahpm

import org.chipsalliance.cde.config.Field

object SSAHPMConsts {
  // ---------- Custom CSR addresses ----------
  // 0x7C0-0x7FF is a common "custom CSR" region
  final val SCCtrl: Int = 0x7C0  // bit0 = enable
  final val SCBase: Int = 0x7C1  // save sp before main
  final val SCArg0: Int = 0x7C2  // callee / ret target
  final val SCArg1: Int = 0x7C3  // callsite pc (optional)
  final val SCType: Int = 0x7C4  // [1:0] 0=CALL, 1=RET
}

// Optional: parameters for SCCodeTable mapping (if you need them later)
case object SCCodeTableBase extends Field[BigInt](BigInt("20000000", 16))
case object SCCodeCallOff  extends Field[BigInt](BigInt(0x100))
case object SCCodeRetOff   extends Field[BigInt](BigInt(0x200))
