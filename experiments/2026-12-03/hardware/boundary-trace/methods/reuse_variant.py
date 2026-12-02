"""Sensitivity comparator: remember the last transmitted callee in the serializer."""
from pathlib import Path
from integrate import once
root=Path(__file__).resolve().parents[1]
original=root/"models/bt8/rtl"
directory=root/"models/bt8r/rtl";directory.mkdir(parents=True,exist_ok=True)
for f in original.iterdir():
    if f.name!="BoundaryTrace.sv" and not (directory/f.name).exists(): (directory/f.name).symlink_to(f.resolve())
s=(original/"BoundaryTrace.sv").read_text()
s=once(s,"  wire [2:0] first_event=", """  reg [39:0] last_addr;
  wire is_call=kind==NEAR_CALL || kind==FAR_CALL;
  wire same_target=is_call && addr==last_addr;
  wire send_addr=is_call && !same_target;
  wire [4:0] flags={width_code,|m,|b,|t};
  wire [2:0] first_event=""")
s=s.replace("(kind==NEAR_CALL || kind==FAR_CALL) ? TARGET : HEADER","send_addr ? TARGET : HEADER")
s=once(s,"8'h00 : {kind,width_code,|m,|b,|t}","8'h00 : same_target ? {3'h0,flags+5'd1} : {kind,flags}")
s=once(s,"  wire push=event_seen", """  always @(posedge clock) begin
    if(reset) last_addr<=0;
    else if(pop && kind==START) last_addr<=cfg_root;
    else if(pop && is_call) last_addr<=addr;
  end
  wire push=event_seen""")
(directory/"BoundaryTrace.sv").write_text(s)
