// One hardware observation window per reset, delimited by entry/return of cfg_root.
// A 16-bit cycle checkpoint bounds all five unsigned per-window deltas.
module BoundaryTrace #(parameter MAX_DEPTH=8, parameter PW=$clog2(MAX_DEPTH)) (
  input clock, reset,
  input [39:0] cfg_root,
  input [5:0] cfg_slots,
  input cfg_lossless, sink_ready,
  input retired, call_i, return_i, trap_i, eret_i,
  input [39:0] target,
  input dmiss, dblocked, dtlb,
  output pause_decode, valid,
  output reg [7:0] octet,
  output event_seen, event_dropped,
  output [2:0] event_kind,
  output active_out, output [5:0] queue_used
);
  localparam START=3'd0, NEAR_CALL=3'd1, FAR_CALL=3'd2, RET=3'd3,
             STOP=3'd4, CHECK=3'd5, TRAP=3'd6, ERET=3'd7;
  reg active, finished;
  reg [15:0] depth, cycles, insts, misses, blocked, tlbs;
  wire [15:0] nc=cycles+16'd1, ni=insts+{15'b0,retired},
              nm=misses+{15'b0,dmiss}, nb=blocked+{15'b0,dblocked}, nt=tlbs+{15'b0,dtlb};
  wire start_now=!active && !finished && retired && call_i && target==cfg_root;
  wire call_now=retired && call_i, ret_now=retired && return_i;
  assign event_seen=start_now || (active && (call_now || ret_now || trap_i || eret_i || cycles==16'hfffe));
  assign event_kind=start_now ? START : call_now ? (target[39:16]==cfg_root[39:16] ? NEAR_CALL : FAR_CALL)
                    : ret_now ? (depth==1 ? STOP : RET) : trap_i ? TRAP : eret_i ? ERET : CHECK;
  reg [PW:0] used;
  reg [PW-1:0] rd, wr;
  wire [5:0] slots=cfg_slots>MAX_DEPTH || cfg_slots<8 ? 6'(MAX_DEPTH) : cfg_slots;
  assign active_out=active;
  assign queue_used=6'(used);
  assign pause_decode=active && cfg_lossless && (queue_used>=slots-6'd4);
  // Type and raw counter windows are buffered. The off-core interface is one byte wide.
  reg [122:0] fifo[0:MAX_DEPTH-1];
  wire [2:0] kind;
  wire [15:0] c,i,m,b,t;
  wire [39:0] addr;
  assign {kind,c,i,m,b,t,addr}=fifo[rd];
  wire tiny=c<=15, wide=c>255;
  wire [1:0] width_code=tiny ? 2'd0 : wide ? 2'd2 : 2'd1;
  localparam HEADER=3'd0, CYC=3'd1, INS=3'd2, MISS=3'd3, BLOCK=3'd4, TLB=3'd5, TARGET=3'd6;
  reg [2:0] field, byte_no;
  reg [2:0] next_field;
  reg [15:0] word_data;
  reg [39:0] last_addr;
  wire is_call=kind==NEAR_CALL || kind==FAR_CALL;
  wire same_target=is_call && addr==last_addr;
  wire send_addr=is_call && !same_target;
  wire [4:0] flags={width_code,|m,|b,|t};
  wire [2:0] first_event=(m!=0) ? MISS : (b!=0) ? BLOCK : (t!=0) ? TLB :
                         send_addr ? TARGET : HEADER;
  always @* begin
    next_field=HEADER;
    case(field)
      HEADER: next_field=(kind==START) ? HEADER : CYC;
      CYC: next_field=tiny ? first_event : INS;
      INS: next_field=first_event;
      MISS: next_field=(b!=0) ? BLOCK : (t!=0) ? TLB :
                       send_addr ? TARGET : HEADER;
      BLOCK: next_field=(t!=0) ? TLB : send_addr ? TARGET : HEADER;
      TLB: next_field=send_addr ? TARGET : HEADER;
      default: next_field=HEADER;
    endcase
    case(field)
      CYC: word_data=c;
      INS: word_data=i;
      MISS: word_data=m;
      BLOCK: word_data=b;
      default: word_data=t;
    endcase
    case (field)
      HEADER: octet=(kind==START) ? 8'h00 : same_target ? {3'h0,flags+5'd1} : {kind,flags};
      CYC: octet=tiny ? {i[3:0],c[3:0]} : byte_no==0 ? c[7:0] : c[15:8];
      TARGET: case (byte_no)
                0: octet=addr[7:0]; 1: octet=addr[15:8]; 2: octet=addr[23:16];
                3: octet=addr[31:24]; default: octet=addr[39:32];
              endcase
      default: octet=byte_no==0 ? word_data[7:0] : word_data[15:8];
    endcase
  end
  assign valid=used!=0;
  wire last_byte=(field==HEADER) || (field==TARGET ? byte_no==(kind==NEAR_CALL ? 3'd1 : 3'd4) : (!wide || byte_no==1));
  wire transfer=valid && sink_ready;
  wire pop=transfer && last_byte && next_field==HEADER;
  always @(posedge clock) begin
    if(reset) last_addr<=0;
    else if(pop && kind==START) last_addr<=cfg_root;
    else if(pop && is_call) last_addr<=addr;
  end
  wire push=event_seen && (queue_used<slots || pop);
  assign event_dropped=event_seen && !push;
  always @(posedge clock) begin
    if(reset) begin
      active<=0; finished<=0; depth<=0;
      cycles<=0; insts<=0; misses<=0; blocked<=0; tlbs<=0;
      rd<=0; wr<=0; used<=0; field<=HEADER; byte_no<=0;
    end else begin
      if(start_now) begin active<=1; depth<=1; end
      if(active && call_now) depth<=depth+16'd1;
      if(active && ret_now) begin
        depth<=depth-16'd1;
        if(depth==1) begin active<=0; finished<=1; end
      end
      if(event_seen) begin cycles<=0; insts<=0; misses<=0; blocked<=0; tlbs<=0; end
      else if(active) begin cycles<=nc; insts<=ni; misses<=nm; blocked<=nb; tlbs<=nt; end
      if(push) begin
        fifo[wr]<={event_kind,nc,ni,nm,nb,nt,target}; wr<=wr+1'b1;
      end
      if(pop) rd<=rd+1'b1;
      if(push!=pop) used<=push ? used+1'b1 : used-1'b1;
      if(transfer) begin
        if(last_byte) begin field<=next_field; byte_no<=0; end
        else byte_no<=byte_no+1'b1;
      end
    end
  end
endmodule
