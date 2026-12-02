#!/usr/bin/env python3
"""Compare the one-iteration and long windows with the identical target ELF and hardware."""
import json
from decode import dump, from_raw, from_wire, metrics
from ssa_reference import read_trace
from verify import root, results, names, load_case, require

observations = {}
for name in names:
    short = {"workload": name, "repetitions": 1,
             "final": {"ssa": f"runs/short-reference/{name}-n1/{name}--ssa",
                       "bt8r": f"runs/calibration/{name}-n1/{name}--bt8r-p1-l1"}}
    long = json.loads((results / f"selection-{name}.json").read_text())
    sdir, ss = load_case(short, "ssa")
    tdir, st = load_case(short, "bt8r")
    ldir, ls = load_case(long, "ssa")
    _, lt = load_case(long, "bt8r")
    require(len({x["elf"] for x in (ss, st, ls, lt)}) == 1, f"Scaling ELF {name}")
    require(len({x["value"] for x in (ss, st, ls, lt)}) == 1, f"Scaling checksum {name}")
    native_fields, native_visits = from_raw(tdir / "raw.tsv.gz", st["root_pc"])
    decoded, visits, _ = from_wire((tdir / "wire.bin").read_bytes(), st["root_pc"])
    require(decoded == native_fields and visits == native_visits and st["drops"] == 0, f"Short bt8r {name}")
    short_rows = dump(sdir / "profile.bin")
    raw_ssa = read_trace(sdir, ss["root_pc"], True)
    require(set(short_rows) == set(decoded) == set(raw_ssa), f"Short counter path sets {name}")
    for path, fields in short_rows.items():
        require(fields == [raw_ssa[path][m] for m in metrics] and fields[2] == decoded[path][2],
                f"Short SSA fields {name} {path}")
    long_paths = set(dump(ldir / "profile.bin"))
    observations[name] = {
        "one_loop_ssa_bytes": (sdir / "profile.bin").stat().st_size,
        "long_ssa_bytes": (ldir / "profile.bin").stat().st_size,
        "one_loop_paths": len(short_rows), "long_paths": len(long_paths),
        "same_paths": set(short_rows) == long_paths,
        "one_loop_wire_bytes": st["bytes"], "long_wire_bytes": lt["bytes"],
        "wire_growth": lt["bytes"] / st["bytes"],
        "short_fields_verified_per_model": len(short_rows) * len(metrics), "elf": ss["elf"],
        "short_ssa_receipt": short["final"]["ssa"] + "/receipt.json"}
(results / "short-to-long.json").write_text(json.dumps(observations, indent=2) + "\n")
print("Short-to-long verification passed:", " ".join(names))
