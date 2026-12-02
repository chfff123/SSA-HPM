"""Independently attribute committed instructions, elapsed cycles, and raw event wires."""
from array import array
from bisect import bisect_right
from collections import defaultdict
import gzip

from decode import metrics as METRICS, control

ROM = range(0x38000000, 0x38001000)
TRAMPOLINE = 0x00028067

def read_trace(run, root_pc, monitored, segments=None):
    trace = run / "raw.tsv.gz"
    event_times = array("Q")
    prefix = [array("Q", [0]) for _ in range(3)]
    with gzip.open(trace, "rt") as f:
        for line in f:
            if line.startswith("E "):
                t, *counts = map(int,line.split()[1:])
                if len(counts) != 3 or (event_times and t <= event_times[-1]):
                    raise ValueError(f"non-unique event sample in {run}")
                event_times.append(t)
                for acc,n in zip(prefix,counts):
                    acc.append(acc[-1]+n)
    rows = defaultdict(lambda: [0]*len(METRICS))
    stack = []
    prev = None
    entering = False
    count = 0
    complete = False
    with gzip.open(trace,"rt") as f:
        for line in f:
            if not line.startswith("C "):
                continue
            _,t,pc,ins = line.split()
            t,pc,ins = int(t),int(pc,16),int(ins,16)
            if not stack:
                if pc != root_pc:
                    prev = (t,pc,ins)
                    continue
                if prev is None or not (prev[1] in ROM and prev[2] == TRAMPOLINE if monitored else control(prev[2])==1):
                    raise ValueError(f"cannot establish root boundary in {run}: {prev}")
                start = prev[0]
                stack.append(pc)
            elif pc in ROM:
                if not monitored or count:
                    raise ValueError(f"unexpected ROM retirement at {pc:x}")
                if ins==TRAMPOLINE:
                    start=t
                continue
            elif entering:
                stack.append(pc)
                entering=False
            count+=1
            transition=control(ins)
            if transition:
                key=tuple(stack)
                if t<=start:
                    raise ValueError("empty accounting window")
                lo,hi=bisect_right(event_times,start),bisect_right(event_times,t)
                elapsed=t-start
                if segments is not None:
                    segments.append((start,t,key))
                values=[elapsed,elapsed,count,*[c[hi]-c[lo] for c in prefix]]
                for i,v in enumerate(values):
                    rows[key][i]+=v
                count=0
                start=t
                if transition<0:
                    stack.pop()
                    if not stack:
                        complete=True
                        break
                else:
                    entering=True
    if not complete or not rows:
        raise ValueError(f"incomplete ROI: {run}")
    return {k:dict(zip(METRICS,v)) for k,v in rows.items()}

