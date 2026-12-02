"""Generate a synthesizable Rocket comparator from a frozen native RTL archive."""
import argparse, hashlib, json, re
from pathlib import Path

def once(s,a,b):
    if s.count(a)!=1: raise ValueError((a,s.count(a)))
    return s.replace(a,b,1)

def make(work, stock, maximum):
    dst=work/"models"/("bt"+str(maximum))/"rtl"
    dst.mkdir(parents=True,exist_ok=True)
    for f in stock.iterdir():
        if f.suffix in (".v",".sv") and f.name not in {"Rocket.sv","RocketTile.sv","DCache.sv"}:
            link=dst/f.name
            if not link.exists(): link.symlink_to(f.resolve())
    (dst/"BoundaryTrace.sv").write_bytes((work/"rtl/BoundaryTrace.sv").read_bytes())
    core=(stock/"Rocket.sv").read_text()
    core=once(core,"module Rocket(","""module Rocket(
  input [39:0] bt_root, input [5:0] bt_slots, input bt_lossless, bt_ready,
  input bt_miss, bt_tlb, output bt_valid, output [7:0] bt_byte,
  output bt_drop, output bt_event, output [2:0] bt_kind,
  output bt_active, output [5:0] bt_used,""")
    core=once(core,"wire             _ctrl_stalld_T_32 =","""wire bt_pause;
  wire             _ctrl_stalld_T_32 = bt_pause |""")
    core=once(core,"endmodule","""  reg [39:0] bt_target;
  always @(posedge clock) if (mem_reg_valid) bt_target <= mem_npc;
  wire [31:0] bt_inst = _csr_io_trace_0_insn;
  wire bt_call = ((bt_inst[6:0]==7'h6f || bt_inst[6:0]==7'h67) && bt_inst[11:7]==1) ||
                 ((bt_inst[15:0] & 16'hf07f)==16'h9002 && bt_inst[11:7]!=0 && bt_inst[1:0]!=3);
  wire bt_ret = bt_inst==32'h8067 || (bt_inst[15:0]==16'h8082);
  wire bt_retired = _csr_io_trace_0_valid && !_csr_io_trace_0_exception;
  wire bt_block = (|_id_ctrl_decoder_decoded_orMatrixOutputs_T_29) && dcache_blocked_blocked && !io_dmem_perf_grant;
  BoundaryTrace #(.MAX_DEPTH(MAXIMUM)) boundary (
    .clock(clock),.reset(reset),.cfg_root(bt_root),.cfg_slots(bt_slots),.cfg_lossless(bt_lossless),.sink_ready(bt_ready),
    .retired(bt_retired),.call_i(bt_call),.return_i(bt_ret),
    .trap_i(_csr_io_trace_0_valid && _csr_io_trace_0_exception),
    .eret_i(bt_retired && (bt_inst==32'h30200073 || bt_inst==32'h10200073 || bt_inst==32'h00200073)),
    .target(bt_target),.dmiss(bt_miss),.dblocked(bt_block),.dtlb(bt_tlb),
    .pause_decode(bt_pause),.valid(bt_valid),.octet(bt_byte),.event_seen(bt_event),.event_dropped(bt_drop),
    .event_kind(bt_kind),.active_out(bt_active),.queue_used(bt_used));
`ifndef SYNTHESIS
  always @(posedge clock) if (!reset) begin
    if (bt_event) $fdisplay(32'h80000002,"BT E %0d %0d %0d %0d",_csr_io_time,bt_kind,bt_drop,bt_used);
    if (bt_valid && bt_ready) $fdisplay(32'h80000002,"BT B %0d %02x",_csr_io_time,bt_byte);
    if ($test$plusargs("bt_oracle") && (bt_active || (bt_event && bt_kind==0))) begin
      if(bt_retired) $fdisplay(32'h80000002,"BT C %0d %x %x",_csr_io_time,_csr_io_trace_0_iaddr,bt_inst);
      if(bt_miss || bt_block || bt_tlb) $fdisplay(32'h80000002,"BT H %0d %0d %0d %0d",_csr_io_time,bt_miss,bt_block,bt_tlb);
    end
  end
`endif
endmodule""".replace("MAXIMUM",str(maximum)))
    (dst/"Rocket.sv").write_text(core)
    d=(stock/"DCache.sv").read_text()
    d=once(d,"module DCache(","module DCache(\n  output bt_acquire, bt_tlb,")
    d=once(d,"endmodule","""  // Rocket DCache.perf.acquire uses the last accepted TileLink A beat.
  wire [26:0] bt_decode = 27'hfff << auto_out_a_bits_size;
  wire [8:0] bt_beats = auto_out_a_bits_opcode[2] ? 9'h0 : ~bt_decode[11:3];
  reg [8:0] bt_remaining;
  always @(posedge clock) begin
    if (reset) bt_remaining <= 0;
    else if (_io_cpu_perf_acquire_T) bt_remaining <= bt_remaining==0 ? bt_beats : bt_remaining-1'b1;
  end
  assign bt_acquire = (bt_remaining==1 || bt_beats==0) && _io_cpu_perf_acquire_T;
  assign bt_tlb = io_ptw_req_ready && io_ptw_req_valid;
endmodule""")
    (dst/"DCache.sv").write_text(d)
    tile=(stock/"RocketTile.sv").read_text()
    # The tile is the simulator's trace sink. Physical implementation uses Rocket's external ports.
    idx=tile.index("  DCache dcache (")
    tile=tile[:idx]+"""  wire bt_miss,bt_tlb,bt_valid,bt_drop,bt_event,bt_active;
  wire [7:0] bt_byte;
  wire [2:0] bt_kind;
  wire [5:0] bt_used;
  reg [39:0] bt_root;
  integer bt_period,bt_capacity,bt_lossless;
  reg [31:0] bt_phase;
  initial begin
    if (!$value$plusargs("bt_root=%h",bt_root)) bt_root=0;
    if (!$value$plusargs("bt_period=%d",bt_period)) bt_period=1;
    if (!$value$plusargs("bt_slots=%d",bt_capacity)) bt_capacity=8;
    if (!$value$plusargs("bt_lossless=%d",bt_lossless)) bt_lossless=1;
  end
  always @(posedge clock) if(reset || bt_phase+1>=bt_period) bt_phase<=0; else bt_phase<=bt_phase+1;
"""+tile[idx:]
    tile=once(tile,"  DCache dcache (","  DCache dcache (\n    .bt_acquire(bt_miss),.bt_tlb(bt_tlb),")
    tile=once(tile,"  Rocket core (","""  Rocket core (
    .bt_root(bt_root),.bt_slots(bt_capacity[5:0]),.bt_lossless(bt_lossless[0]),.bt_ready(bt_phase==0),
    .bt_miss(bt_miss),.bt_tlb(bt_tlb),.bt_valid(bt_valid),.bt_byte(bt_byte),.bt_drop(bt_drop),
    .bt_event(bt_event),.bt_kind(bt_kind),.bt_active(bt_active),.bt_used(bt_used),""")
    (dst/"RocketTile.sv").write_text(tile)
    (dst.parent/"rtl.sha256").write_text("".join(hashlib.sha256(f.read_bytes()).hexdigest()+"  "+f.name+"\n" for f in sorted(dst.iterdir())))
if __name__=="__main__":
    ap=argparse.ArgumentParser()
    ap.add_argument("stock",type=Path); ap.add_argument("maximum",type=int,choices=(8,32))
    a=ap.parse_args(); make(Path(__file__).resolve().parents[1],a.stock,a.maximum)
