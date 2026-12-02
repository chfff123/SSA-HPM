package freechips.rocketchip.rocket.ssahpm

import chisel3._
import chisel3.util.HasBlackBoxInline

/** Glitch-free low-transparent enable followed by a positive-edge register bank. */
class SsaHpmWordGate extends BlackBox with HasBlackBoxInline {
  val io = IO(new Bundle {
    val clk = Input(Clock())
    val enable = Input(Bool())
    val gated = Output(Clock())
  })
  setInline("SsaHpmWordGate.v",
    """module SsaHpmWordGate(input clk, input enable, output gated);
      |`ifdef SSA_HPM_NANGATE45
      |  CLKGATE_X1 cell_gate (.CK(clk), .E(enable), .GCK(gated));
      |`else
      |  reg enable_low /* verilator clock_enable */;
      |  always @(*) begin
      |    if (!clk) enable_low = enable;
      |  end
      |  assign gated = clk & enable_low;
      |`endif
      |endmodule
      |""".stripMargin)
}
