#!/usr/bin/env python3
"""Verify matched inputs, reconstruct counters from independent raw retirement, and assess 134 KiB retention."""
import argparse
import csv
import gzip
import hashlib
import json
import struct
from pathlib import Path

from decode import control, dump, from_raw, from_wire, metrics, packets
from ssa_reference import read_trace

root = Path(__file__).resolve().parents[1]
results = root / "results"
budget = 134 * 1024
names = ("crc32", "slre", "picojpeg")
def require(condition, message):
    if not condition:
        raise ValueError(message)

def sha(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()

def load_case(selection, model):
    name, n = selection["workload"], selection["repetitions"]
    case = root / selection["final"][model]
    r = json.loads((case / "receipt.json").read_text())
    require(r["name"] == name and r["model"] == model and r["repetitions"] == n, f"Case identity {case}")
    require(r["exit"] == 0 and r["pass"] == 1 and r["seed"] == 1, f"Completion {case}")
    elf = root / "inputs" / name / "plain.elf"
    require(r["elf"] == sha(elf) and r["simulator"] == sha(root / "models" / model / "simulator"), f"Binary {case}")
    cfg = struct.pack("<II", int(model == "ssa"), n)
    require(cfg == (case / "bt.cfg").read_bytes() == bytes.fromhex(r["cfg_hex"]), f"Configuration {case}")
    expected = (0x5353415041495232, int(model == "ssa"), r["cycles"], r["retired"], r["value"], 1, r["contexts"])
    profile = (case / "profile.bin").read_bytes()
    require(struct.unpack_from("<7Q", profile) == expected and len(profile) == 56 + 64*r["contexts"], f"Profile {case}")
    require(r["profile_sha256"] == sha(case / "profile.bin") and r["wire_sha256"] == sha(case / "wire.bin"), f"Output hash {case}")
    require((case / "wire.bin").stat().st_size == r["bytes"], f"Output length {case}")
    return case, r

def retired_stream(path, root_pc):
    """Hash every retired application PC and opcode from root entry through the matching return."""
    h = hashlib.sha256()
    depth = count = 0
    with gzip.open(path, "rt") as f:
        for line in f:
            if not line.startswith("C "):
                continue
            _, _, pc_hex, word_hex = line.split()
            pc, word = int(pc_hex, 16), int(word_hex, 16)
            if depth == 0:
                if pc != root_pc:
                    continue
                depth = 1
            h.update(struct.pack("<QI", pc, word))
            count += 1
            depth += control(word)
            if depth == 0:
                return count, h.hexdigest()
    raise ValueError(f"Incomplete application stream {path}")

def retention(wire, root_pc):
    prefix = wire[:budget]
    total_cycles = events = 0
    root_end = partial = False
    try:
        for kind, counters, _ in packets(prefix, root_pc):
            events += 1
            root_end |= kind == 4
            if counters:
                total_cycles += counters[0]
    except ValueError as e:
        if str(e) != "partial field at end of byte stream" or len(wire) <= budget:
            raise
        partial = True
    return {"capacity_bytes": budget, "retained_bytes": len(prefix), "overflow_bytes": len(wire)-len(prefix),
            "complete_packets": events, "partial_last_packet": partial, "root_end_retained": root_end,
            "cycles_in_complete_packets": total_cycles}

def verify(name):
    selection = json.loads((results / f"selection-{name}.json").read_text())
    cases = {m: load_case(selection, m) for m in ("stock", "ssa", "bt8r")}
    native_dir, native = cases["stock"]
    ssa_dir, ssa = cases["ssa"]
    trace_dir, trace = cases["bt8r"]
    short = json.loads((root / "provenance" / f"short-{name}.json").read_text())
    require(len({x["elf"] for _, x in cases.values()}) == 1, f"Shared ELF {name}")
    require(all(x["value"] == short["value"] for _, x in cases.values()), f"Workload return {name}")
    require(trace["slots"] == 8 and trace["period"] == 1 and trace["lossless"] == 1 and trace["drops"] == 0, "Trace mode")
    require(trace["bytes"] >= budget, f"Window too short {name}")
    pc = trace["root_pc"]
    wire = (trace_dir / "wire.bin").read_bytes()
    decoded, visits, kinds = from_wire(wire, pc)
    observed, observed_visits = from_raw(trace_dir / "raw.tsv.gz", pc)
    require(decoded == observed and visits == observed_visits, f"Trace raw counters or visits {name}")
    with gzip.open(trace_dir / "events.tsv.gz", "rt") as f:
        count = 0
        for kind, _, _ in packets(wire, pc):
            line = f.readline()
            require(bool(line), f"Missing hardware event for packet {count}")
            _, generated, dropped, used = map(int, line.split())
            require(generated == kind and dropped == 0 and 0 <= used <= 8, f"FIFO event {name} {count}")
            count += 1
        require(not f.readline() and count == trace["events"], f"FIFO event count {name}")
    require(kinds[0] == kinds[4] == 1, "Expected one continuous root interval")
    window_cycles = sum(v[0] for v in decoded.values())
    require(window_cycles == trace["stop"] - trace["start"], "Trace ROI duration")
    sig_native = retired_stream(native_dir / "raw.tsv.gz", pc)
    sig_trace = retired_stream(trace_dir / "raw.tsv.gz", pc)
    require(sig_native == sig_trace and native["retired"] == trace["retired"], f"Native application stream {name}")
    ssa_rows = dump(ssa_dir / "profile.bin")
    ssa_reference = read_trace(ssa_dir, pc, True)
    require(set(ssa_rows) == set(decoded) == set(ssa_reference), f"SSA context paths {name}")
    for path, values in ssa_rows.items():
        for idx, metric in enumerate(metrics):
            require(values[idx] == ssa_reference[path][metric],
                    f"SSA raw mismatch {name} {path} {metric}: {values[idx]} vs {ssa_reference[path][metric]}")
        require(values[2] == decoded[path][2], f"Application instret by path {name} {path}")
    require(sum(row[2] for row in decoded.values()) == sig_native[0], f"Total application retirements {name}")
    cap = retention(wire, pc)
    require(cap["root_end_retained"] == (len(wire) <= budget), f"Endpoint at cap {name}")
    (results / f"retained-{name}.bin").write_bytes(wire[:budget])
    cap["sha256"] = sha(results / f"retained-{name}.bin")
    cap["event_coverage"] = cap["complete_packets"] / trace["events"]
    cap["cycle_coverage"] = cap["cycles_in_complete_packets"] / window_cycles
    detail = results / f"contexts-{name}.csv"
    with detail.open("w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["pc_path", "visits", "field", "bt8r_wire", "bt8r_raw", "ssa_profile", "ssa_raw"])
        for path in sorted(decoded):
            for j, metric in enumerate(metrics):
                w.writerow(["/".join(hex(x) for x in path), visits[path], metric, decoded[path][j],
                            observed[path][j], ssa_rows[path][j], ssa_reference[path][metric]])
    summary = {"workload": name, "repetitions": selection["repetitions"], "elf": trace["elf"], "program_value": trace["value"],
               "cycles": {m: r["cycles"] for m, (_, r) in cases.items()},
               "retired": {m: r["retired"] for m, (_, r) in cases.items()},
               "simulator_seconds": {m: r["elapsed_seconds"] for m, (_, r) in cases.items()},
               "profile_bytes": (ssa_dir / "profile.bin").stat().st_size, "ssa_contexts": len(ssa_rows),
               "wire_bytes": len(wire), "wire_sha256": sha(trace_dir / "wire.bin"), "events": trace["events"],
               "fifo_drops": trace["drops"], "peak_fifo_at_event": trace["max_used_at_event"],
               "roi_cycles": window_cycles, "last_byte_after_stop_cycles": trace["last_tx"] - trace["stop"],
               "application_retirements": sig_native[0], "pc_opcode_sha256": sig_native[1],
               "path_visits": sum(visits.values()), "paths": len(decoded), "six_fields_checked_per_model": 6*len(decoded),
               "retention": cap, "validation": "PASS"}
    (results / f"verified-{name}.json").write_text(json.dumps(summary, indent=2) + "\n")
    return summary

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("workload", nargs="*", metavar="WORKLOAD")
    a = p.parse_args()
    if set(a.workload) - set(names):
        p.error("Valid workloads are crc32, slre and picojpeg")
    for w in a.workload or names:
        data = verify(w)
        print(w, data["validation"], data["wire_bytes"], data["paths"], flush=True)
