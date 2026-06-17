package chipyard

import scala.collection.mutable.ArrayBuffer

import org.chipsalliance.cde.config.Parameters
import org.chipsalliance.diplomacy.lazymodule._
import freechips.rocketchip.subsystem._
import freechips.rocketchip.tilelink._
import freechips.rocketchip.devices.tilelink.TLROM
import freechips.rocketchip.rocket.ssahpm.SSAHPMConsts
case class SCCodeTableParams(
  base: BigInt = SSAHPMConsts.SC_CODE_TABLE_BASE,
  size: Int = SSAHPMConsts.SC_CODE_TABLE_SIZE.toInt,
  name: String = "sccodetable"
)

object SCCodeTable {
  // RISC-V ret = jalr x0, x1, 0
  private val RET_INST = 0x00008067

  private def encodeCsrr(rd: Int, csr: Int): Int = {
    val opcode = 0x73
    val funct3 = 0x2 // CSRRS
    (csr << 20) | (0 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeSlli(rd: Int, rs1: Int, shamt: Int): Int = {
    val opcode = 0x13
    val funct3 = 0x1
    (shamt << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeSrli(rd: Int, rs1: Int, shamt: Int): Int = {
    val opcode = 0x13
    val funct3 = 0x5
    val funct7 = 0x00
    (funct7 << 25) | ((shamt & 0x3f) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeJalr(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x67
    val funct3 = 0x0
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeCsrw(csr: Int, rs: Int): Int = {
    val opcode = 0x73
    val funct3 = 0x1 // CSRRW
    (csr << 20) | (rs << 15) | (funct3 << 12) | (0 << 7) | opcode
  }

  private def encodeSub(rd: Int, rs1: Int, rs2: Int): Int = {
    val opcode = 0x33
    val funct3 = 0x0
    val funct7 = 0x20
    (funct7 << 25) | (rs2 << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeAdd(rd: Int, rs1: Int, rs2: Int): Int = {
    val opcode = 0x33
    val funct3 = 0x0
    val funct7 = 0x00
    (funct7 << 25) | (rs2 << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeXor(rd: Int, rs1: Int, rs2: Int): Int = {
    val opcode = 0x33
    val funct3 = 0x4
    val funct7 = 0x00
    (funct7 << 25) | (rs2 << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeAddi(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x13
    val funct3 = 0x0
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeAndi(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x13
    val funct3 = 0x7
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeSltiu(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x13
    val funct3 = 0x3
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeJal(rd: Int, imm: Int): Int = {
    val opcode = 0x6f
    val imm20    = (imm >> 20) & 0x1
    val imm10_1  = (imm >> 1)  & 0x3ff
    val imm11    = (imm >> 11) & 0x1
    val imm19_12 = (imm >> 12) & 0xff
    (imm20 << 31) | (imm19_12 << 12) | (imm11 << 20) | (imm10_1 << 21) | (rd << 7) | opcode
  }

  private def encodeBeq(rs1: Int, rs2: Int, imm: Int): Int = {
    val opcode = 0x63
    val funct3 = 0x0
    val imm12   = (imm >> 12) & 0x1
    val imm10_5 = (imm >> 5)  & 0x3f
    val imm4_1  = (imm >> 1)  & 0xf
    val imm11   = (imm >> 11) & 0x1
    (imm12 << 31) | (imm10_5 << 25) | (rs2 << 20) | (rs1 << 15) |
      (funct3 << 12) | (imm4_1 << 8) | (imm11 << 7) | opcode
  }

  private def encodeBne(rs1: Int, rs2: Int, imm: Int): Int = {
    val opcode = 0x63
    val funct3 = 0x1
    val imm12   = (imm >> 12) & 0x1
    val imm10_5 = (imm >> 5)  & 0x3f
    val imm4_1  = (imm >> 1)  & 0xf
    val imm11   = (imm >> 11) & 0x1
    (imm12 << 31) | (imm10_5 << 25) | (rs2 << 20) | (rs1 << 15) |
      (funct3 << 12) | (imm4_1 << 8) | (imm11 << 7) | opcode
  }

  private def encodeLd(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x03
    val funct3 = 0x3
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeLw(rd: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x03
    val funct3 = 0x2
    ((imm & 0xfff) << 20) | (rs1 << 15) | (funct3 << 12) | (rd << 7) | opcode
  }

  private def encodeSd(rs2: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x23
    val funct3 = 0x3
    val imm11_5 = (imm >> 5) & 0x7f
    val imm4_0  = imm & 0x1f
    (imm11_5 << 25) | (rs2 << 20) | (rs1 << 15) | (funct3 << 12) |
      (imm4_0 << 7) | opcode
  }

  private def encodeSw(rs2: Int, rs1: Int, imm: Int): Int = {
    val opcode = 0x23
    val funct3 = 0x2
    val imm11_5 = (imm >> 5) & 0x7f
    val imm4_0  = imm & 0x1f
    (imm11_5 << 25) | (rs2 << 20) | (rs1 << 15) | (funct3 << 12) |
      (imm4_0 << 7) | opcode
  }

  private val regWalker   = 31
  private val regTarget   = SSAHPMConsts.SC_CT_TARGET_REG
  private val regTmp0     = SSAHPMConsts.SC_CT_TMP0_REG
  private val regTmp1     = SSAHPMConsts.SC_CT_TMP1_REG
  private val regBase     = SSAHPMConsts.SC_CT_BASE_REG
  private val regBucket   = SSAHPMConsts.SC_CT_BUCKET_REG
  private val regLookupId = SSAHPMConsts.SC_CT_LOOKUP_ID_REG

  private def wordToBytesLE(x: Int): Seq[Byte] = Seq(
    (x & 0xff).toByte,
    ((x >> 8) & 0xff).toByte,
    ((x >> 16) & 0xff).toByte,
    ((x >> 24) & 0xff).toByte
  )

  private def putWord(buf: Array[Byte], off: Int, inst: Int): Unit = {
    val bs = wordToBytesLE(inst)
    buf(off + 0) = bs(0)
    buf(off + 1) = bs(1)
    buf(off + 2) = bs(2)
    buf(off + 3) = bs(3)
  }

  private def buildContents(params: SCCodeTableParams): Seq[Byte] = {
    val buf = Array.fill[Byte](params.size)(0)

    val hashOff   = SSAHPMConsts.SC_FUNC_HASH_OFF.toInt
    val lookupOff = SSAHPMConsts.SC_FUNC_LOOKUP_OFF.toInt
    val createOff = SSAHPMConsts.SC_FUNC_CREATE_OFF.toInt
    val recordOff = SSAHPMConsts.SC_FUNC_RECORD_OFF.toInt

    final class Asm(val base: Int) {
    private val insts = ArrayBuffer[Int]()
    private val labels = scala.collection.mutable.HashMap[String, Int]()
    private val patches = ArrayBuffer[() => Unit]()

    def pc: Int = base + insts.length * 4
    def bytes: Int = insts.length * 4

    def label(name: String): Unit = labels(name) = pc
    def emit(inst: Int): Unit = insts += inst

    def emitJalAbs(abs: Int): Unit =
      emit(encodeJal(0, abs - pc))

    def emitJalLabel(name: String): Unit = {
      val idx = insts.length
      insts += 0
      patches += (() => insts(idx) = encodeJal(0, labels(name) - (base + idx * 4)))
    }

    def emitBeqLabel(rs1: Int, rs2: Int, name: String): Unit = {
      val idx = insts.length
      insts += 0
      patches += (() => insts(idx) = encodeBeq(rs1, rs2, labels(name) - (base + idx * 4)))
    }

    def emitBneLabel(rs1: Int, rs2: Int, name: String): Unit = {
      val idx = insts.length
      insts += 0
      patches += (() => insts(idx) = encodeBne(rs1, rs2, labels(name) - (base + idx * 4)))
    }

    def flush(): Unit = {
      patches.foreach(_())
      insts.zipWithIndex.foreach { case (inst, i) =>
        putWord(buf, base + i * 4, inst)
      }
    }
  }

  def emitAddiConst(a: Asm, rd: Int, rs1: Int, imm: Int): Unit = {
    var rem = imm
    var src = rs1
    if (imm == 0) {
      if (rd != rs1) a.emit(encodeAddi(rd, rs1, 0))
      return
    }
    while (rem != 0) {
      val step =
        if (rem > 2047) 2047
        else if (rem < -2048) -2048
        else rem
      a.emit(encodeAddi(rd, src, step))
      src = rd
      rem -= step
    }
  }

  def emitDictHeadAddr(a: Asm, dst: Int, bucketReg: Int): Unit = {
    a.emit(encodeAddi(regTmp0, bucketReg, 1))
    a.emit(encodeSlli(regTmp0, regTmp0, SSAHPMConsts.SC_DICT_HEAD_SHIFT))
    emitAddiConst(a, dst, regBase, -SSAHPMConsts.SC_STACK_BYTES.toInt)
    a.emit(encodeSub(dst, dst, regTmp0))
  }

  def emitHpeBaseFromId(a: Asm, dst: Int, idReg: Int): Unit = {
    a.emit(encodeSlli(regTmp0, idReg, SSAHPMConsts.HPE_RECORD_SHIFT))
    emitAddiConst(
      a,
      dst,
      regBase,
      -(SSAHPMConsts.SC_STACK_BYTES.toInt + SSAHPMConsts.SC_DICT_BYTES.toInt)
    )
    a.emit(encodeSub(dst, dst, regTmp0))
  }

  def emitPackSCStackEntry(a: Asm, dst: Int, parentReg: Int, calleeReg: Int): Unit = {
  // entry[63:18] = callee[45:0]
  // entry[17:0]  = parent[17:0]
  a.emit(encodeSlli(dst, calleeReg, SSAHPMConsts.SC_STACK_CALLEE_SHIFT))
  a.emit(encodeAdd(dst, dst, parentReg))
  }

  def emitJumpToRegTarget(a: Asm): Unit = {
    a.emit(encodeSlli(regTarget, regTarget, 2))
    a.emit(encodeJalr(0, regTarget, 0))
  }

  def emitSnapshotCounters(a: Asm): Unit = {
    a.emit(encodeCsrr(regTmp0, freechips.rocketchip.rocket.CSRs.cycle))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_CYCLE, regTmp0))

    a.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_CUR_TIME))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_TIME, regTmp0))

    a.emit(encodeCsrr(regTmp0, freechips.rocketchip.rocket.CSRs.instret))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_INSTRET, regTmp0))

    a.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_CUR_DMISS))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_DMISS, regTmp0))

    a.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_CUR_DBLOCKED))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_DBLOCKED, regTmp0))

    a.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_CUR_DTLB_MISS))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_SNAP_DTLB_MISS, regTmp0))
  }

  def emitSnapshotAndJumpToArg0(a: Asm): Unit = {
    emitSnapshotCounters(a)
    a.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
    emitJumpToRegTarget(a)
  }

  def emitSnapshotAndJumpToArg2(a: Asm): Unit = {
    emitSnapshotCounters(a)
    a.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG2))
    emitJumpToRegTarget(a)
  }

  def emitCaptureDeltaCounter(
    a: Asm,
    curCSR: Int,
    snapCSR: Int,
    deltaCSR: Int
  ): Unit = {
    a.emit(encodeCsrr(regTmp0, curCSR))
    a.emit(encodeCsrr(regTmp1, snapCSR))
    a.emit(encodeSub(regTmp0, regTmp0, regTmp1))
    a.emit(encodeCsrw(deltaCSR, regTmp0))
  }

  def emitAddDeltaCounter(
    a: Asm,
    deltaCSR: Int,
    hpeOff: Int
  ): Unit = {
    a.emit(encodeCsrr(regTmp0, deltaCSR))
    a.emit(encodeLd(regTarget, regWalker, hpeOff))
    a.emit(encodeAdd(regTarget, regTarget, regTmp0))
    a.emit(encodeSd(regTarget, regWalker, hpeOff))
  }

  def emitCaptureAllDeltas(a: Asm): Unit = {
    emitCaptureDeltaCounter(
      a,
      freechips.rocketchip.rocket.CSRs.cycle,
      SSAHPMConsts.CSR_SSC_SNAP_CYCLE,
      SSAHPMConsts.CSR_SSC_DELTA_CYCLE
    )

    emitCaptureDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_CUR_TIME,
      SSAHPMConsts.CSR_SSC_SNAP_TIME,
      SSAHPMConsts.CSR_SSC_DELTA_TIME
    )

    emitCaptureDeltaCounter(
      a,
      freechips.rocketchip.rocket.CSRs.instret,
      SSAHPMConsts.CSR_SSC_SNAP_INSTRET,
      SSAHPMConsts.CSR_SSC_DELTA_INSTRET
    )

    emitCaptureDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_CUR_DMISS,
      SSAHPMConsts.CSR_SSC_SNAP_DMISS,
      SSAHPMConsts.CSR_SSC_DELTA_DMISS
    )

    emitCaptureDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_CUR_DBLOCKED,
      SSAHPMConsts.CSR_SSC_SNAP_DBLOCKED,
      SSAHPMConsts.CSR_SSC_DELTA_DBLOCKED
    )

    emitCaptureDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_CUR_DTLB_MISS,
      SSAHPMConsts.CSR_SSC_SNAP_DTLB_MISS,
      SSAHPMConsts.CSR_SSC_DELTA_DTLB_MISS
    )
  }

  def emitAddAllDeltasToHpe(a: Asm): Unit = {
    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_CYCLE,
      SSAHPMConsts.HPE_CYCLE_OFF
    )

    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_TIME,
      SSAHPMConsts.HPE_TIME_OFF
    )

    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_INSTRET,
      SSAHPMConsts.HPE_INSTRET_OFF
    )

    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_DMISS,
      SSAHPMConsts.HPE_DMISS_OFF
    )

    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_DBLOCKED,
      SSAHPMConsts.HPE_DBLOCKED_OFF
    )

    emitAddDeltaCounter(
      a,
      SSAHPMConsts.CSR_SSC_DELTA_DTLB_MISS,
      SSAHPMConsts.HPE_DTLB_MISS_OFF
    )
  }

  def emitAccumulateContextIfValid(a: Asm, idReg: Int, doneLabel: String): Unit = {
    a.emitBeqLabel(idReg, 0, doneLabel)
    a.emit(encodeSltiu(regTmp0, idReg, SSAHPMConsts.HPE_RECORD_NUM + 1))
    a.emitBeqLabel(regTmp0, 0, doneLabel)
    emitCaptureAllDeltas(a)
    a.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
    emitHpeBaseFromId(a, regWalker, idReg)
    emitAddAllDeltasToHpe(a)
  }

  val hash = new Asm(hashOff)
  hash.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_CURSC))
  emitAccumulateContextIfValid(hash, regLookupId, "parent_settle_done")
  hash.label("parent_settle_done")

  hash.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  hash.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_CURSC))
  hash.emit(encodeSrli(regTmp1, regTarget, 18))
  hash.emit(encodeXor(regTmp0, regTmp0, regTarget))
  hash.emit(encodeXor(regTmp0, regTmp0, regTmp1))
  hash.emit(encodeSrli(regTmp1, regTarget, 36))
  hash.emit(encodeAdd(regTmp0, regTmp0, regTmp1))
  hash.emit(encodeAndi(regBucket, regTmp0, SSAHPMConsts.SC_DICT_NUM_BUCKETS - 1))
  hash.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_BUCKET, regBucket))
  hash.emit(encodeAddi(regTmp0, 0, SSAHPMConsts.SC_CTRL_LOOKUP))
  hash.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CTRL, regTmp0))
  hash.emitJalAbs(lookupOff)

  val lookup = new Asm(lookupOff)
  lookup.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  lookup.emit(encodeCsrr(regBucket, SSAHPMConsts.CSR_SSC_BUCKET))
  lookup.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  lookup.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))

  emitDictHeadAddr(lookup, regWalker, regBucket)
  lookup.emit(encodeLw(regLookupId, regWalker, SSAHPMConsts.SC_DICT_HEAD_OFF))
  lookup.emit(encodeAddi(regBucket, 0, 0))

  lookup.label("loop")
  lookup.emitBeqLabel(regLookupId, 0, "miss")
  lookup.emit(encodeSltiu(regTmp0, regLookupId, SSAHPMConsts.HPE_RECORD_NUM + 1))
  lookup.emitBeqLabel(regTmp0, 0, "miss")
  lookup.emit(encodeAddi(regBucket, regBucket, 1))
  lookup.emit(encodeSltiu(regTmp0, regBucket, SSAHPMConsts.SC_MAX_CHAIN_WALK + 1))
  lookup.emitBeqLabel(regTmp0, 0, "trampoline")

  emitHpeBaseFromId(lookup, regWalker, regLookupId)
  lookup.emit(encodeLd(regTmp0, regWalker, SSAHPMConsts.HPE_PARENT_OFF))
  lookup.emitBneLabel(regTmp0, regTmp1, "next")
  lookup.emit(encodeLd(regTmp0, regWalker, SSAHPMConsts.HPE_CALLEE_OFF))
  lookup.emitBneLabel(regTmp0, regTarget, "next")

  lookup.emit(encodeAddi(regTmp0, 0, 1))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, regTmp0))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  lookup.emit(encodeAddi(regTmp0, 0, SSAHPMConsts.SC_CTRL_ENTER_HIT))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CTRL, regTmp0))

  lookup.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  lookup.emit(encodeAddi(regTmp0, regTmp0, 1))
  lookup.emit(encodeSltiu(regWalker, regTmp0, SSAHPMConsts.SC_STACK_DEPTH + 1))
  lookup.emitBeqLabel(regWalker, 0, "trampoline")
  lookup.emit(encodeSlli(regWalker, regTmp0, SSAHPMConsts.SC_STACK_SLOT_SHIFT))
  lookup.emit(encodeSub(regWalker, regBase, regWalker))

// regBucket 在这里已经不再需要，用来暂存 parent
  lookup.emit(encodeAddi(regBucket, regTmp1, 0))
  emitPackSCStackEntry(lookup, regTmp1, regBucket, regTarget)
  lookup.emit(encodeSd(regTmp1, regWalker, SSAHPMConsts.SC_STACK_ENTRY_OFF))

  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regLookupId))

  emitSnapshotAndJumpToArg0(lookup)

  lookup.label("next")
  lookup.emit(encodeLd(regLookupId, regWalker, SSAHPMConsts.HPE_NEXT_OFF))
  lookup.emitJalLabel("loop")

  lookup.label("trampoline")
  emitJumpToRegTarget(lookup)

  lookup.label("miss")
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, 0))
  lookup.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_NEXTFREE))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  lookup.emitJalAbs(createOff)

  val create = new Asm(createOff)
  create.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  create.emit(encodeCsrr(regBucket, SSAHPMConsts.CSR_SSC_BUCKET))
  create.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_LOOKUP_ID))
  create.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  create.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  create.emitBeqLabel(regLookupId, 0, "overflow")
  create.emit(encodeSltiu(regTmp0, regLookupId, SSAHPMConsts.HPE_RECORD_NUM + 1))
  create.emitBeqLabel(regTmp0, 0, "overflow")
  create.emit(encodeAddi(regTmp0, 0, SSAHPMConsts.SC_CTRL_CREATE))
  create.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CTRL, regTmp0))

  emitHpeBaseFromId(create, regWalker, regLookupId)
  create.emit(encodeAddi(regTmp0, 0, 1))
  create.emit(encodeSd(regTmp0, regWalker, SSAHPMConsts.HPE_VALID_OFF))
  create.emit(encodeSd(regTarget, regWalker, SSAHPMConsts.HPE_CALLEE_OFF))
  create.emit(encodeSd(regTmp1, regWalker, SSAHPMConsts.HPE_PARENT_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_NEXT_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_CYCLE_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_TIME_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_INSTRET_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DMISS_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DBLOCKED_OFF))
  create.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DTLB_MISS_OFF))

  emitDictHeadAddr(create, regTarget, regBucket)
  create.emit(encodeLw(regWalker, regTarget, SSAHPMConsts.SC_DICT_HEAD_OFF))
  create.emit(encodeAddi(regBucket, 0, 0))
  create.emitBeqLabel(regWalker, 0, "head_empty")

  create.label("tail_loop")
  create.emitBeqLabel(regWalker, 0, "head_empty")
  create.emit(encodeSltiu(regTmp0, regWalker, SSAHPMConsts.HPE_RECORD_NUM + 1))
  create.emitBeqLabel(regTmp0, 0, "overflow")
  create.emit(encodeAddi(regBucket, regBucket, 1))
  create.emit(encodeSltiu(regTmp0, regBucket, SSAHPMConsts.SC_MAX_CHAIN_WALK + 1))
  create.emitBeqLabel(regTmp0, 0, "overflow")
  create.emit(encodeSlli(regTmp0, regWalker, SSAHPMConsts.HPE_RECORD_SHIFT))
  emitAddiConst(
    create,
    regTmp1,
    regBase,
    -(SSAHPMConsts.SC_STACK_BYTES.toInt + SSAHPMConsts.SC_DICT_BYTES.toInt)
  )
  create.emit(encodeSub(regTmp1, regTmp1, regTmp0))
  create.emit(encodeLd(regTmp0, regTmp1, SSAHPMConsts.HPE_NEXT_OFF))
  create.emitBeqLabel(regTmp0, 0, "tail_found")
  create.emit(encodeAddi(regWalker, regTmp0, 0))
  create.emitJalLabel("tail_loop")

  create.label("tail_found")
  create.emit(encodeSd(regLookupId, regTmp1, SSAHPMConsts.HPE_NEXT_OFF))
  create.emitJalLabel("link_done")

  create.label("head_empty")
  create.emit(encodeSw(regLookupId, regTarget, SSAHPMConsts.SC_DICT_HEAD_OFF))

  create.label("link_done")
  create.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  create.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  create.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  create.emit(encodeAddi(regTmp0, regTmp0, 1))
  create.emit(encodeSltiu(regWalker, regTmp0, SSAHPMConsts.SC_STACK_DEPTH + 1))
  create.emitBeqLabel(regWalker, 0, "overflow")
  create.emit(encodeSlli(regWalker, regTmp0, SSAHPMConsts.SC_STACK_SLOT_SHIFT))
  create.emit(encodeSub(regWalker, regBase, regWalker))

// regBucket 在这里同样不再需要，用来暂存 parent
  create.emit(encodeAddi(regBucket, regTmp1, 0))
  emitPackSCStackEntry(create, regTmp1, regBucket, regTarget)
  create.emit(encodeSd(regTmp1, regWalker, SSAHPMConsts.SC_STACK_ENTRY_OFF))

  create.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  create.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regLookupId))
  create.emit(encodeAddi(regTmp0, regLookupId, 1))
  create.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_NEXTFREE, regTmp0))

  emitSnapshotAndJumpToArg0(create)

  create.label("overflow")
  emitJumpToRegTarget(create)

  val record = new Asm(recordOff)
  record.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_CURSC))
  emitAccumulateContextIfValid(record, regLookupId, "trampoline")

  record.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  record.emit(encodeAddi(regTmp1, 0, 1))
  record.emitBeqLabel(regTmp0, 0, "trampoline")
  record.emit(encodeSltiu(regTarget, regTmp0, SSAHPMConsts.SC_STACK_DEPTH + 1))
  record.emitBeqLabel(regTarget, 0, "trampoline")
  record.emitBeqLabel(regTmp0, regTmp1, "top")

// 非顶层返回：先按“当前 top slot”取 parent，再把 sp 减 1
  record.emit(encodeSlli(regTarget, regTmp0, SSAHPMConsts.SC_STACK_SLOT_SHIFT))
  record.emit(encodeSub(regTarget, regBase, regTarget))

// 读整个 64-bit packed SCStackEntry
  record.emit(encodeLd(regTmp1, regTarget, SSAHPMConsts.SC_STACK_ENTRY_OFF))

// 取低 18 bit ParentSC： (entry << 46) >> 46
  record.emit(encodeSlli(regTmp1, regTmp1, SSAHPMConsts.SC_STACK_PARENT_EXTRACT_LEFT_SHIFT))
  record.emit(encodeSrli(regTmp1, regTmp1, SSAHPMConsts.SC_STACK_PARENT_EXTRACT_RIGHT_SHIFT))

  record.emit(encodeAddi(regTmp0, regTmp0, -1))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regTmp1))
  record.emit(encodeAddi(regTmp1, 0, SSAHPMConsts.SC_CTRL_RECORD_COMMIT))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CTRL, regTmp1))
  emitSnapshotAndJumpToArg2(record)

  record.label("top")
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, 0))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, 0))
  record.emit(encodeAddi(regTmp1, 0, SSAHPMConsts.SC_CTRL_SESSION_END))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CTRL, regTmp1))

  record.label("trampoline")
  record.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG2))
  emitJumpToRegTarget(record)

  require(hash.bytes   <= (lookupOff - hashOff),   "HASH section overflow")
  require(lookup.bytes <= (createOff - lookupOff), "LOOKUP section overflow")
  require(create.bytes <= (recordOff - createOff), "CREATE section overflow")
  require(record.bytes <= (params.size - recordOff), "RECORD section overflow")

  hash.flush()
  lookup.flush()
  create.flush()
  record.flush()

  buf.toSeq
}

def attach(
  params: SCCodeTableParams,
  subsystem: BaseSubsystem with HasHierarchicalElements,
  where: TLBusWrapperLocation
  )(implicit p: Parameters): TLROM = {
  val tlbus = subsystem.locateTLBusWrapper(where)

  val scCodeTableDomainWrapper =
    tlbus.generateSynchronousDomain(params.name).suggestName(s"${params.name}_domain")

  val scCodeTable = scCodeTableDomainWrapper {
    LazyModule(
      new TLROM(
        params.base,
        params.size,
        buildContents(params).toIndexedSeq,
        executable = true,
        beatBytes = tlbus.beatBytes
      )
    )
  }

  scCodeTable.node := tlbus.coupleTo(params.name) {
    TLFragmenter(tlbus, Some(params.name)) := _
  }

  scCodeTable
  }
}
