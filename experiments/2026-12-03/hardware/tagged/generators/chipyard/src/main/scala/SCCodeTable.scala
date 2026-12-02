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

  private def encodeCsrwi(csr: Int, value: Int): Int = {
    require(value >= 0 && value < 32)
    (csr << 20) | (value << 15) | (5 << 12) | 0x73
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
  val spillOff = SSAHPMConsts.SC_FUNC_SPILL_OFF.toInt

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

    def emitJalLabel(name: String, link: Int = 0): Unit = {
      val idx = insts.length
      insts += 0
      patches += (() => insts(idx) = encodeJal(link, labels(name) - (base + idx * 4)))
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
    val prefixBytes = SSAHPMConsts.SC_STACK_BYTES + SSAHPMConsts.SC_DICT_BYTES
    val recordBytes = BigInt(1) << SSAHPMConsts.HPE_RECORD_SHIFT
    val bias = prefixBytes / recordBytes
    if (prefixBytes % recordBytes == 0 && bias <= 2047) {
      // Stack and dictionary occupy an integral number of record slots.
      a.emit(encodeAddi(regTmp0, idReg, bias.toInt))
      a.emit(encodeSlli(regTmp0, regTmp0, SSAHPMConsts.HPE_RECORD_SHIFT))
      a.emit(encodeSub(dst, regBase, regTmp0))
    } else {
      a.emit(encodeSlli(regTmp0, idReg, SSAHPMConsts.HPE_RECORD_SHIFT))
      emitAddiConst(a, dst, regBase, -prefixBytes.toInt)
      a.emit(encodeSub(dst, dst, regTmp0))
    }
  }

  def emitPackSCStackEntry(a: Asm, dst: Int, parentReg: Int, calleeReg: Int): Unit = {
  // entry[63:18] = callee[45:0]
  // entry[17:0]  = parent[17:0]
  a.emit(encodeSlli(dst, calleeReg, SSAHPMConsts.SC_STACK_CALLEE_SHIFT))
  a.emit(encodeAdd(dst, dst, parentReg))
  }

  def emitResumeApplication(a: Asm): Unit = {
    a.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_RESUME_PC))
    a.emit(encodeJalr(0, regTarget, 0))
  }

  def emitReject(a: Asm, label: String, reason: Int): Unit = {
    a.label(label)
    a.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, reason))
    emitResumeApplication(a)
  }

  def emitAddDeltaCounter(a: Asm, deltaCSR: Int, hpeOff: Int, skipZero: Boolean = false, scope: String = ""): Unit = {
    val done = s"${scope}delta_done_$hpeOff"
    if (skipZero) {
      a.emit(encodeCsrr(regTmp0, deltaCSR))
      a.emitBeqLabel(regTmp0, 0, done)
      a.emit(encodeLd(regTarget, regWalker, hpeOff))
    } else {
      // A CSR read separates a load from its consuming add on the Rocket pipeline.
      a.emit(encodeLd(regTarget, regWalker, hpeOff))
      a.emit(encodeCsrr(regTmp0, deltaCSR))
    }
    a.emit(encodeAdd(regTarget, regTarget, regTmp0))
    a.emit(encodeSd(regTarget, regWalker, hpeOff))
    if (skipZero) a.label(done)
  }

  def emitAddAllDeltasToHpe(a: Asm, scope: String = ""): Unit = {
    import SSAHPMConsts._
    emitAddDeltaCounter(a, CSR_SSC_DELTA_CYCLE, HPE_CYCLE_OFF)
    emitAddDeltaCounter(a, CSR_SSC_DELTA_TIME, HPE_TIME_OFF)
    emitAddDeltaCounter(a, CSR_SSC_DELTA_INSTRET, HPE_INSTRET_OFF)
    emitAddDeltaCounter(a, CSR_SSC_DELTA_DMISS, HPE_DMISS_OFF, skipZero = true, scope = scope)
    emitAddDeltaCounter(a, CSR_SSC_DELTA_DBLOCKED, HPE_DBLOCKED_OFF)
    emitAddDeltaCounter(a, CSR_SSC_DELTA_DTLB_MISS, HPE_DTLB_MISS_OFF, skipZero = true, scope = scope)
  }

  def emitAccumulateContextIfValid(a: Asm, idReg: Int, doneLabel: String): Unit = {
    a.emitBeqLabel(idReg, 0, doneLabel)
    a.emit(encodeSltiu(regTmp0, idReg, SSAHPMConsts.HPE_RECORD_NUM + 1))
    a.emitBeqLabel(regTmp0, 0, doneLabel)
    emitHpeBaseFromId(a, regWalker, idReg)
    emitAddAllDeltasToHpe(a)
  }

  def emitNewRecord(a: Asm): Unit = {
    emitHpeBaseFromId(a, regWalker, regLookupId)
    a.emit(encodeAddi(regTmp0, 0, 1))
    a.emit(encodeSd(regTmp0, regWalker, SSAHPMConsts.HPE_VALID_OFF))
    a.emit(encodeSd(regTarget, regWalker, SSAHPMConsts.HPE_CALLEE_OFF))
    a.emit(encodeSd(regTmp1, regWalker, SSAHPMConsts.HPE_PARENT_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_NEXT_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_CYCLE_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_TIME_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_INSTRET_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DMISS_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DBLOCKED_OFF))
    a.emit(encodeSd(0, regWalker, SSAHPMConsts.HPE_DTLB_MISS_OFF))
  }

  def emitPushCreated(a: Asm): Unit = {
    a.emit(encodeAddi(regTmp0, regTmp0, 1))
    a.emit(encodeSlli(regWalker, regTmp0, SSAHPMConsts.SC_STACK_SLOT_SHIFT))
    a.emit(encodeSub(regWalker, regBase, regWalker))

    emitPackSCStackEntry(a, regBucket, regTmp1, regTarget)
    a.emit(encodeSd(regBucket, regWalker, SSAHPMConsts.SC_STACK_ENTRY_OFF))

    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regLookupId))
    a.emit(encodeAddi(regTmp0, regLookupId, 1))
    a.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_NEXTFREE, regTmp0))

    emitResumeApplication(a)
  }

  val hash = new Asm(hashOff)
  hash.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  hash.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  emitAccumulateContextIfValid(hash, regTmp1, "parent_settle_done")
  hash.label("parent_settle_done")
  val settledCall = hash.pc

  hash.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  hash.emit(encodeSrli(regWalker, regTarget, 18))
  hash.emit(encodeXor(regTmp0, regTmp1, regTarget))
  hash.emit(encodeXor(regTmp0, regTmp0, regWalker))
  hash.emit(encodeSrli(regWalker, regTarget, 36))
  hash.emit(encodeAdd(regTmp0, regTmp0, regWalker))
  hash.emit(encodeAndi(regBucket, regTmp0, SSAHPMConsts.SC_DICT_NUM_BUCKETS - 1))
  hash.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_BUCKET, regBucket))
  hash.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_LOOKUP))

  val lookup = new Asm(lookupOff)
  lookup.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  lookup.emit(encodeCsrr(regBucket, SSAHPMConsts.CSR_SSC_BUCKET))
  lookup.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  lookup.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  // HASH has exactly the same four operands ready. Direct LOOKUP entry keeps its prologue.
  hash.emitJalAbs(lookup.pc)

  emitDictHeadAddr(lookup, regWalker, regBucket)
  lookup.emit(encodeLw(regLookupId, regWalker, SSAHPMConsts.SC_DICT_HEAD_OFF))
  require(SSAHPMConsts.SC_MAX_CHAIN_WALK >= 1 && SSAHPMConsts.SC_MAX_CHAIN_WALK <= 2047)
  // Empty is known from the dictionary load. Keep its publication and stack
  // update consecutive; a populated head enters the bounded candidate walk.
  lookup.emitBneLabel(regLookupId, 0, "nonempty")
  lookup.emit(encodeAddi(regBucket, regWalker, 0))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, 0))
  lookup.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_NEXTFREE))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  lookup.emitBeqLabel(regLookupId, 0, "empty_record_full")
  lookup.emit(encodeSltiu(regTmp0, regLookupId, SSAHPMConsts.HPE_RECORD_NUM + 1))
  lookup.emitBeqLabel(regTmp0, 0, "empty_record_full")
  lookup.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  lookup.emit(encodeSltiu(regWalker, regTmp0, SSAHPMConsts.SC_STACK_DEPTH))
  lookup.emitBeqLabel(regWalker, 0, "stack_full")
  lookup.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_CREATE))
  emitNewRecord(lookup)
  lookup.emit(encodeSw(regLookupId, regBucket, SSAHPMConsts.SC_DICT_HEAD_OFF))
  lookup.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  emitPushCreated(lookup)

  lookup.label("nonempty")
  lookup.emit(encodeAddi(regBucket, 0, SSAHPMConsts.SC_MAX_CHAIN_WALK))
  lookup.label("loop")
  lookup.emit(encodeSltiu(regTmp0, regLookupId, SSAHPMConsts.HPE_RECORD_NUM + 1))
  lookup.emitBeqLabel(regTmp0, 0, "invalid_link")

  emitHpeBaseFromId(lookup, regWalker, regLookupId)
  lookup.emit(encodeLd(regTmp0, regWalker, SSAHPMConsts.HPE_PARENT_OFF))
  lookup.emitBneLabel(regTmp0, regTmp1, "next")
  lookup.emit(encodeLd(regTmp0, regWalker, SSAHPMConsts.HPE_CALLEE_OFF))
  lookup.emitBneLabel(regTmp0, regTarget, "next")

  lookup.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, 1))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  lookup.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_ENTER_HIT))

  lookup.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  lookup.emit(encodeAddi(regTmp0, regTmp0, 1))
  lookup.emit(encodeSltiu(regWalker, regTmp0, SSAHPMConsts.SC_STACK_DEPTH + 1))
  lookup.emitBeqLabel(regWalker, 0, "stack_full")
  lookup.emit(encodeSlli(regWalker, regTmp0, SSAHPMConsts.SC_STACK_SLOT_SHIFT))
  lookup.emit(encodeSub(regWalker, regBase, regWalker))

  emitPackSCStackEntry(lookup, regBucket, regTmp1, regTarget)
  lookup.emit(encodeSd(regBucket, regWalker, SSAHPMConsts.SC_STACK_ENTRY_OFF))

  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regLookupId))

  emitResumeApplication(lookup)

  lookup.label("next")
  lookup.emit(encodeLd(regLookupId, regWalker, SSAHPMConsts.HPE_NEXT_OFF))
  lookup.emit(encodeAddi(regBucket, regBucket, -1))
  lookup.emitBeqLabel(regBucket, 0, "chain_full")
  lookup.emitBneLabel(regLookupId, 0, "loop")
  lookup.emitJalLabel("miss")
  // Eight nonmatching valid candidates already occupy this bucket.
  emitReject(lookup, "chain_full", SSAHPMConsts.SC_CTRL_FAIL_CHAIN)
  emitReject(lookup, "stack_full", SSAHPMConsts.SC_CTRL_FAIL_STACK)
  emitReject(lookup, "invalid_link", SSAHPMConsts.SC_CTRL_FAIL_LINK)

  lookup.label("miss")
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, 0))
  lookup.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_NEXTFREE))
  lookup.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  lookup.emitJalAbs(createOff)
  emitReject(lookup, "empty_record_full", SSAHPMConsts.SC_CTRL_FAIL_RECORD)

  val create = new Asm(createOff)
  create.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  create.emit(encodeCsrr(regBucket, SSAHPMConsts.CSR_SSC_BUCKET))
  create.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_LOOKUP_ID))
  create.emit(encodeCsrr(regTarget, SSAHPMConsts.CSR_SSC_ARG0))
  create.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  create.emitBeqLabel(regLookupId, 0, "record_full")
  create.emit(encodeSltiu(regTmp0, regLookupId, SSAHPMConsts.HPE_RECORD_NUM + 1))
  create.emitBeqLabel(regTmp0, 0, "record_full")
  // Prove capacity before publishing a record or a dictionary link.
  create.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  create.emit(encodeSltiu(regWalker, regTmp0, SSAHPMConsts.SC_STACK_DEPTH))
  create.emitBeqLabel(regWalker, 0, "stack_full")
  create.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_CREATE))

  emitNewRecord(create)

  emitDictHeadAddr(create, regTarget, regBucket)
  create.emit(encodeLw(regWalker, regTarget, SSAHPMConsts.SC_DICT_HEAD_OFF))
  create.emit(encodeAddi(regBucket, 0, 0))
  create.emitBeqLabel(regWalker, 0, "head_empty")

  create.label("tail_loop")
  create.emitBeqLabel(regWalker, 0, "head_empty")
  create.emit(encodeSltiu(regTmp0, regWalker, SSAHPMConsts.HPE_RECORD_NUM + 1))
  create.emitBeqLabel(regTmp0, 0, "overflow")
  create.emit(encodeAddi(regBucket, regBucket, 1))
  create.emit(encodeSltiu(regTmp0, regBucket, SSAHPMConsts.SC_MAX_CHAIN_WALK))
  create.emitBeqLabel(regTmp0, 0, "overflow")
  emitHpeBaseFromId(create, regTmp1, regWalker)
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
  emitPushCreated(create)

  emitReject(create, "overflow", SSAHPMConsts.SC_CTRL_FAIL_LINK)
  emitReject(create, "record_full", SSAHPMConsts.SC_CTRL_FAIL_RECORD)
  emitReject(create, "stack_full", SSAHPMConsts.SC_CTRL_FAIL_STACK)

  val record = new Asm(recordOff)
  record.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  record.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_SSC_CURSC))
  emitAccumulateContextIfValid(record, regLookupId, "trampoline")
  val settledReturn = record.pc

  record.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  record.emit(encodeAddi(regTmp1, 0, 1))
  record.emitBeqLabel(regTmp0, 0, "trampoline")
  record.emit(encodeSltiu(regTarget, regTmp0, SSAHPMConsts.SC_STACK_DEPTH + 1))
  record.emitBeqLabel(regTarget, 0, "trampoline")
  record.emitBeqLabel(regTmp0, regTmp1, "top")

  // An immutable HPE already names the caller. Its cache line was just settled.
  record.emit(encodeLd(regTmp1, regWalker, SSAHPMConsts.HPE_PARENT_OFF))

  record.emit(encodeAddi(regTmp0, regTmp0, -1))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regTmp1))
  record.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_RECORD_COMMIT))
  emitResumeApplication(record)

  record.label("top")
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, 0))
  record.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, 0))
  record.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_SESSION_END))

  record.label("trampoline")
  emitResumeApplication(record)

  // Merge the final live interval with the deferred bank for the same ID.
  // This touches each dirty record once per slow transition.
  val spill = new Asm(spillOff)
  spill.emit(encodeCsrr(regBase, SSAHPMConsts.CSR_SSC_BASE))
  spill.emit(encodeCsrr(regTmp1, SSAHPMConsts.CSR_SSC_CURSC))
  spill.emit(encodeAddi(regBucket, 0, 0))
  val spillFields = Seq(
    (SSAHPMConsts.CSR_EDGE_CYCLE, SSAHPMConsts.CSR_SSC_DELTA_CYCLE, SSAHPMConsts.HPE_CYCLE_OFF),
    (SSAHPMConsts.CSR_EDGE_CYCLE, SSAHPMConsts.CSR_SSC_DELTA_TIME, SSAHPMConsts.HPE_TIME_OFF),
    (SSAHPMConsts.CSR_EDGE_INSTRET, SSAHPMConsts.CSR_SSC_DELTA_INSTRET, SSAHPMConsts.HPE_INSTRET_OFF),
    (SSAHPMConsts.CSR_EDGE_DMISS, SSAHPMConsts.CSR_SSC_DELTA_DMISS, SSAHPMConsts.HPE_DMISS_OFF),
    (SSAHPMConsts.CSR_EDGE_DBLOCKED, SSAHPMConsts.CSR_SSC_DELTA_DBLOCKED, SSAHPMConsts.HPE_DBLOCKED_OFF),
    (SSAHPMConsts.CSR_EDGE_DTLB_MISS, SSAHPMConsts.CSR_SSC_DELTA_DTLB_MISS, SSAHPMConsts.HPE_DTLB_MISS_OFF))
  for (bank <- Seq(SSAHPMConsts.SC_CTRL_SPILL_PARENT, SSAHPMConsts.SC_CTRL_SPILL_CHILD)) {
    spill.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, bank))
    spill.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_EDGE_ID))
    val deferredOnly = s"deferred_$bank"
    val complete = s"done_$bank"
    // Zero is an empty bank. Each nonzero ID appears in at most one bank.
    spill.emitBeqLabel(regLookupId, 0, complete)
    emitHpeBaseFromId(spill, regWalker, regLookupId)
    spill.emitBneLabel(regLookupId, regTmp1, deferredOnly)
    spill.emitJalLabel("merge_live_deferred", regBucket)
    // The positive record displacement also marks that the live interval was settled.
    spill.emit(encodeSub(regBucket, regBase, regWalker))
    spill.emitJalLabel(complete)
    spill.label(deferredOnly)
    for ((source, _, offset) <- spillFields) {
      if (offset != SSAHPMConsts.HPE_TIME_OFF) spill.emit(encodeCsrr(regTmp0, source))
      val skip = s"zero_${bank}_$offset"
      val sparse = offset == SSAHPMConsts.HPE_DMISS_OFF || offset == SSAHPMConsts.HPE_DTLB_MISS_OFF
      if (sparse) spill.emitBeqLabel(regTmp0, 0, skip)
      spill.emit(encodeLd(regTarget, regWalker, offset))
      spill.emit(encodeAdd(regTarget, regTarget, regTmp0))
      spill.emit(encodeSd(regTarget, regWalker, offset))
      if (sparse) spill.label(skip)
    }
    spill.label(complete)
  }
  // A third context can cause this spill. Settle its live interval once and
  // make the same fast lookup/return continuation available to it.
  spill.emitBneLabel(regBucket, 0, "drained")
  spill.emitBeqLabel(regTmp1, 0, "drained")
  spill.emit(encodeSltiu(regTmp0, regTmp1, SSAHPMConsts.HPE_RECORD_NUM + 1))
  spill.emitBeqLabel(regTmp0, 0, "drained")
  emitHpeBaseFromId(spill, regWalker, regTmp1)
  emitAddAllDeltasToHpe(spill, scope = "unbuffered_live_")
  spill.emit(encodeSub(regBucket, regBase, regWalker))
  spill.label("drained")
  spill.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_SPILL_DONE))
  spill.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_TYPE))
  spill.emit(encodeAddi(regLookupId, 0, SSAHPMConsts.SC_TYPE_CALL))
  spill.emitBeqLabel(regTmp0, regLookupId, "call")
  spill.emitBeqLabel(regBucket, 0, "ordinary_return")
  spill.emit(encodeSub(regWalker, regBase, regBucket))
  spill.emitJalAbs(settledReturn)
  spill.label("ordinary_return")
  spill.emitJalAbs(recordOff)
  spill.label("call")
  spill.emitBeqLabel(regBucket, 0, "ordinary_call")
  spill.emit(encodeCsrr(regLookupId, SSAHPMConsts.CSR_MEMO_CHILD))
  spill.emitBeqLabel(regLookupId, 0, "lookup")
  // This slot already holds this exact parent/callee pair.
  spill.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_LOOKUP_HIT, 1))
  spill.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_LOOKUP_ID, regLookupId))
  spill.emit(encodeCsrwi(SSAHPMConsts.CSR_SSC_CTRL, SSAHPMConsts.SC_CTRL_ENTER_HIT))
  spill.emit(encodeCsrr(regTmp0, SSAHPMConsts.CSR_SSC_STACK_SP))
  spill.emit(encodeAddi(regTmp0, regTmp0, 1))
  spill.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_STACK_SP, regTmp0))
  spill.emit(encodeCsrw(SSAHPMConsts.CSR_SSC_CURSC, regLookupId))
  emitResumeApplication(spill)
  spill.label("lookup")
  spill.emitJalAbs(settledCall)
  spill.label("ordinary_call")
  spill.emitJalAbs(hashOff)

  // x29 is scratch until the caller records the matched HPE displacement.
  // A private ROM return through x29 leaves the application return path untouched.
  spill.label("merge_live_deferred")
  for ((source, delta, offset) <- spillFields) {
    // CYCLE and TIME share the deferred increment, but have independent
    // live deltas and independent 64-bit totals in the record.
    if (offset != SSAHPMConsts.HPE_TIME_OFF) spill.emit(encodeCsrr(regTmp0, source))
    spill.emit(encodeCsrr(regLookupId, delta))
    val sparse = offset == SSAHPMConsts.HPE_DMISS_OFF || offset == SSAHPMConsts.HPE_DTLB_MISS_OFF
    val skip = s"merged_zero_$offset"
    if (!sparse) spill.emit(encodeLd(regTarget, regWalker, offset))
    spill.emit(encodeAdd(regLookupId, regTmp0, regLookupId))
    if (sparse) {
      spill.emitBeqLabel(regLookupId, 0, skip)
      spill.emit(encodeLd(regTarget, regWalker, offset))
    }
    spill.emit(encodeAdd(regTarget, regTarget, regLookupId))
    spill.emit(encodeSd(regTarget, regWalker, offset))
    if (sparse) spill.label(skip)
  }
  spill.emit(encodeJalr(0, regBucket, 0))

  require(hash.bytes   <= (lookupOff - hashOff),   "HASH section overflow")
  require(lookup.bytes <= (createOff - lookupOff), "LOOKUP section overflow")
  require(create.bytes <= (recordOff - createOff), "CREATE section overflow")
  require(record.bytes <= (spillOff - recordOff), "RECORD section overflow")
  require(spill.bytes <= (params.size - spillOff), "SPILL section overflow")

  hash.flush()
  lookup.flush()
  create.flush()
  record.flush()
  spill.flush()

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
