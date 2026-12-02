"""Decode only the wire protocol, and reconstruct separate truth from retired PCs and raw wires."""
import gzip, struct
from bisect import bisect_right
from collections import Counter, defaultdict
from pathlib import Path
from array import array
metrics=("cycle","time","instret","dmiss","dblocked","dtlb_miss")
def packets(data,root):
    pos=0
    def get(n):
        nonlocal pos
        if pos+n>len(data): raise ValueError("partial field at end of byte stream")
        v=int.from_bytes(data[pos:pos+n],"little"); pos+=n; return v
    last=root
    while pos<len(data):
        head=get(1); kind=head>>5; fmt=(head>>3)&3
        repeat=kind==0 and head!=0
        if repeat:
            if head>24: raise ValueError("reserved repeat code")
            head-=1; fmt=(head>>3)&3
            kind=1 if last>>16==root>>16 else 2
        if kind==0:
            if head: raise ValueError("invalid start")
            yield 0,None,None; continue
        if fmt==3: raise ValueError("invalid field width")
        n=2 if fmt==2 else 1
        if fmt==0:
            z=get(1); c,i=z&15,z>>4
        else: c,i=get(n),get(n)
        events=[get(n) if head&bit else 0 for bit in (4,2,1)]
        if not c or i>c or any(k>c for k in events): raise ValueError(("invalid delta",head,c,i,events))
        addr=last if repeat else ((root&~65535)|get(2)) if kind==1 else get(5) if kind==2 else None
        if addr is not None: last=addr
        yield kind,[c,c,i,*events],addr
def from_wire(data,root):
    rows=defaultdict(lambda:[0]*6); visits=Counter(); stack=[]; ended=False; kinds=Counter()
    for k,values,addr in packets(data,root):
        kinds[k]+=1
        if k==0:
            if stack or ended: raise ValueError("duplicate start")
            stack.append(root); visits[tuple(stack)]+=1; continue
        if not stack or ended: raise ValueError("orphan record")
        bucket=rows[tuple(stack)]
        for j,v in enumerate(values): bucket[j]+=v
        if k in (1,2): stack.append(addr); visits[tuple(stack)]+=1
        if k in (3,4):
            if (len(stack)==1)!=(k==4): raise ValueError("return depth")
            stack.pop(); ended=k==4
    if not ended or stack: raise ValueError("unterminated byte stream")
    return dict(rows),visits,kinds
def control(ins):
    if ins&3==3:
        if ins==0x8067:return -1
        return int(ins&127 in (0x6f,0x67) and (ins>>7)&31==1)
    if ins&65535==0x8082: return -1
    return int(ins&0xf07f==0x9002 and (ins>>7)&31!=0)
def from_raw(path,root):
    times=array("Q"); pref=[array("Q",[0]) for _ in range(3)]
    with gzip.open(path,"rt") as raw:
        for line in raw:
            if line.startswith("E "):
                t,*counts=map(int,line.split()[1:])
                if times and t<=times[-1]: raise ValueError("event clock order")
                times.append(t)
                for x,v in zip(pref,counts): x.append(x[-1]+v)
    rows=defaultdict(lambda:[0]*6); visits=Counter()
    stack=[]; prev=None; entering=False; closed=False; count=0
    with gzip.open(path,"rt") as raw:
        for line in raw:
            if not line.startswith("C "): continue
            _,ts,pcstr,opcode=line.split(); t,pc,ins=int(ts),int(pcstr,16),int(opcode,16)
            if not stack:
                if pc!=root:
                    prev=(t,ins); continue
                if prev is None or control(prev[1])!=1: raise ValueError("missing entry call")
                start=prev[0]; stack=[pc]; visits[tuple(stack)]+=1
            elif entering:
                stack.append(pc); visits[tuple(stack)]+=1; entering=False
            count+=1; change=control(ins)
            if not change: continue
            key=tuple(stack); lo,hi=bisect_right(times,start),bisect_right(times,t)
            values=[t-start,t-start,count,*[a[hi]-a[lo] for a in pref]]
            for j,v in enumerate(values): rows[key][j]+=v
            start=t; count=0
            if change>0: entering=True
            else:
                stack.pop()
                if not stack: closed=True; break
    if not closed: raise ValueError("incomplete raw retired path")
    return dict(rows),visits
def dump(path):
    data=path.read_bytes(); magic,mode,cyc,i,val,passed,n=struct.unpack_from("<7Q",data)
    if (magic,mode,passed,len(data))!=(0x5353415041495232,1,1,56+64*n): raise ValueError("bad dump")
    keys=[()]; rows={}
    for idx in range(n):
        parent,encoded,*fields=struct.unpack_from("<8Q",data,56+idx*64)
        key=encoded>>2; callee=((key&((1<<45)-1))<<2)|((key>>45)<<1)
        path=keys[parent]+(callee,)
        if path in rows: raise ValueError("duplicate context")
        keys.append(path); rows[path]=fields
    return rows
