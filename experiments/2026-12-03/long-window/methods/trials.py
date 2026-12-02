"""Run exact-ELF trials and persist wire bytes, generated-boundary audit and raw reference separately."""
import argparse, csv, gzip, hashlib, json, os, re, struct, subprocess, time
import tempfile
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
root=Path(__file__).resolve().parents[1]
stock=root/"models/stock/simulator"
ssa=root/"models/ssa/simulator"
kit=root/"runtime"
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
sentinels=("crc32","slre","picojpeg")
commit=re.compile(rb"^C0:\s*(\d+)\s+\[1\]\s+pc=\[([0-9a-f]+)\].*?inst=\[([0-9a-f]+)\]")
def symbol(dir,name):
    return next(int(z.split()[0],16) for z in (dir/"plain.symbols").read_text().splitlines() if z.split()[-1]==name)
def memop(ins):
    op=ins&127; width=(ins>>12)&7
    if op in (3,7,35,39):
        size=(1<<(width&3)) if op in (3,35) or width in (2,3) else 0
        return ("load" if op in (3,7) else "store",size)
    if ins&3!=3 and (ins>>13)&7 in (1,2,3,5,6,7) and ins&3 in (0,2):
        fn=(ins>>13)&7
        return ("store" if fn>=5 else "load",4 if fn in (2,6) else 8)
    return None
def run(name, model, repetitions, phase, period=1, lossless=1):
    src=root/"inputs"/name; elf=src/"plain.elf"
    pc=symbol(src,"ssa_run_workload"); finish=symbol(src,"pair_finish")
    traced=model.startswith("bt"); slots=int(re.fullmatch(r"bt(8|32)r?",model)[1]) if traced else 0
    label=f"{name}--{model}"+(f"-p{period}-l{lossless}" if traced else "")
    parent = root/"runs"/phase/f"{name}-n{repetitions}"
    parent.mkdir(parents=True, exist_ok=True)
    final = parent/label
    done = final/"receipt.json"
    cfg = struct.pack("<II", int(model=="ssa"), repetitions)
    sim=(root/"models"/model/"simulator") if traced else ssa if model=="ssa" else stock
    debug=(name in sentinels or name=="core-train-base") and model in ("stock","ssa")
    cmd=["/lib64/ld-linux-x86-64.so.2","--inhibit-rpath","","--library-path",str(kit/"lib"),str(sim),
        "+permissive","+verilator+seed+1","+dramsim","+dramsim_ini_dir="+str(kit/"dramsim"),
        "+max-cycles=25000000","+loadmem="+str(elf)]
    if traced: cmd += [f"+bt_root={pc:x}",f"+bt_slots={slots}",f"+bt_period={period}",f"+bt_lossless={lossless}","+bt_oracle"]
    if debug: cmd+=["+verbose"]
    cmd+=["+permissive-off",str(elf)]
    ident=dict(name=name,model=model,period=period if traced else None,slots=slots,lossless=lossless if traced else None,
               elf=sha(elf),simulator=sha(sim),root_pc=pc,seed=1,command=cmd,repetitions=repetitions,cfg_hex=cfg.hex())
    if done.exists():
        previous=json.loads(done.read_text())
        if all(previous.get(k)==v for k,v in ident.items()) and previous["exit"]==0 and previous["pass"]==1: return final
        raise RuntimeError("Prior trial identity or status mismatch: "+label)
    dest=Path(tempfile.mkdtemp(prefix="."+label+"-",dir=parent))
    (dest/"bt.cfg").write_bytes(cfg)
    (dest/"started.json").write_text(json.dumps(ident,indent=2)+"\n")
    started=time.monotonic(); counts=Counter(); max_used=0; event0=event1=last_tx=None
    rom=Counter(); raw_mem=Counter(); inside=False
    previous_commit = None
    preceding_events = []
    finish_seen = False
    proc=subprocess.Popen(cmd,cwd=dest,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,bufsize=1<<19,env={**os.environ,"TMPDIR":str(root/"tmp")})
    with gzip.open(dest/"raw.tsv.gz","wb",compresslevel=1) as raw, gzip.open(dest/"events.tsv.gz","wb",compresslevel=1) as ev, (dest/"wire.bin").open("wb") as wire, gzip.open(dest/"sim.log.gz","wb",compresslevel=1) as log:
        for line in proc.stdout:
            if line.startswith(b"BT "):
                words=line.split(); typ=words[1]; t=int(words[2])
                if typ==b"B":
                    wire.write(bytes([int(words[3],16)])); last_tx=t
                elif typ==b"E":
                    k,drop,used=map(int,words[3:]); counts[k]+=1; counts["drops"]+=drop; max_used=max(max_used,used)
                    if k==0: event0=t
                    if k==4: event1=t
                    ev.write(b" ".join(words[2:])+b"\n")
                elif typ==b"C":
                    raw.write(b" ".join(words[1:])+b"\n"); op=memop(int(words[4],16))
                    if op: raw_mem[op[0]+"_ops"]+=1; raw_mem[op[0]+"_bytes"]+=op[1]
                elif typ==b"H": raw.write(b"E "+b" ".join(words[2:])+b"\n")
                continue
            if line.startswith(b"C0:") and debug:
                m=commit.match(line)
                if not m: continue
                clock,at,ins=int(m[1]),int(m[2],16),int(m[3],16)
                row = b"C " + b" ".join(m.groups()) + b"\n"
                if at == pc and not inside and not finish_seen:
                    if previous_commit is None:
                        raise ValueError("Missing commit before workload entry")
                    raw.write(previous_commit)
                    raw.writelines(preceding_events)
                    preceding_events.clear()
                    inside = True
                if at == finish:
                    inside = False
                    finish_seen = True
                if not inside and not finish_seen:
                    previous_commit = row
                    preceding_events.clear()
                if inside:
                    raw.write(row)
                    if 0x38000000<=at<0x38001000:
                        op=memop(ins)
                        if op: rom[op[0]+"_ops"]+=1; rom[op[0]+"_bytes"]+=op[1]
                continue
            if debug and line.startswith(b"[raw-hpm]"):
                event = b"E " + line.split(b"]", 1)[1].strip() + b"\n"
                if inside:
                    raw.write(event)
                elif previous_commit is not None and not finish_seen:
                    preceding_events.append(event)
                continue
            if not line.startswith((b"[edge-",b"[memo-",b"[raw-",b"C0:")): log.write(line)
    rc=proc.wait(); profile=dest/"profile.bin"
    if debug and not finish_seen:
        raise RuntimeError((label, "Missing pair_finish boundary", rc))
    header=struct.unpack_from("<7Q",profile.read_bytes()) if profile.exists() else (0,0,0,0,0,0,0)
    magic,mode,cycles,insts,value,passed,n=header
    if rc or magic!=0x5353415041495232 or mode!=int(model=="ssa") or passed!=1 or profile.stat().st_size!=56+64*n:
        raise RuntimeError((label,"invalid target output",rc,header))
    if traced and (event0 is None or event1 is None or last_tx is None or (lossless and counts["drops"])):
        raise RuntimeError((label,"missing ROI or overflow",counts))
    rec=dict(ident,exit=rc,cycles=cycles,retired=insts,value=value,contexts=n,**{"pass":passed},
             bytes=(dest/"wire.bin").stat().st_size,wire_sha256=sha(dest/"wire.bin"),profile_sha256=sha(profile),
             events=sum(counts[k] for k in range(8)),kinds={k:counts[k] for k in range(8)},drops=counts["drops"],
             max_used_at_event=max_used,start=event0,stop=event1,last_tx=last_tx,rom_memory=dict(rom),application_memory=dict(raw_mem),
             debug=debug,elapsed_seconds=round(time.monotonic()-started,2))
    (dest/"receipt.json").write_text(json.dumps(rec,indent=2)+"\n")
    dest.rename(final)
    return final
