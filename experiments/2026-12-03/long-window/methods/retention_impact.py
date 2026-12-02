#!/usr/bin/env python3
"""Compare a retained bt8r prefix with the full stream and the tagged SSA snapshot."""
import argparse
import json
from collections import defaultdict
from pathlib import Path

from decode import dump, from_wire, metrics, packets


def prefix_counts(wire, root_pc, limit):
    rows = defaultdict(lambda: [0] * len(metrics))
    stack = []
    partial = False
    try:
        for kind, counts, address in packets(wire[:limit], root_pc):
            if kind == 0:
                if stack:
                    raise ValueError("Unexpected root entry")
                stack.append(root_pc)
                rows[tuple(stack)]
                continue
            if not stack:
                raise ValueError("Record outside the root")
            current = rows[tuple(stack)]
            for i, value in enumerate(counts):
                current[i] += value
            if kind in (1, 2):
                stack.append(address)
                rows[tuple(stack)]
            elif kind in (3, 4):
                stack.pop()
    except ValueError as error:
        if str(error) != "partial field at end of byte stream" or limit >= len(wire):
            raise
        partial = True
    return dict(rows), partial


def leaders(rows):
    highest = max(values[0] for values in rows.values())
    return sorted(path for path, values in rows.items() if values[0] == highest)


def pcs(path):
    return [hex(pc) for pc in path]


def evaluate(root, workload, capacity):
    results = root / "results"
    selected = json.loads((results / f"selection-{workload}.json").read_text())["final"]
    trace = root / selected["bt8r"]
    root_pc = json.loads((trace / "receipt.json").read_text())["root_pc"]
    wire = (trace / "wire.bin").read_bytes()
    complete, _, _ = from_wire(wire, root_pc)
    snapshot = dump(root / selected["ssa"] / "profile.bin")
    if complete.keys() != snapshot.keys():
        raise ValueError(f"Path sets differ for {workload}")
    retained, partial = prefix_counts(wire, root_pc, capacity)
    if retained.keys() - complete.keys():
        raise ValueError(f"Unexpected path in the prefix for {workload}")
    differences = []
    for path, counts in sorted(complete.items()):
        prefix = retained.get(path, [0] * len(metrics))
        changed = [metric for metric, actual, expected in zip(metrics, prefix, counts)
                   if actual != expected]
        if changed:
            differences.append({"path": pcs(path), "fields": changed})
    whole_leaders = leaders(complete)
    retained_leaders = leaders(retained) if retained else []
    ssa_leaders = leaders(snapshot)
    return {"workload": workload, "stream_bytes": len(wire),
            "retained_bytes": min(capacity, len(wire)), "partial_last_packet": partial,
            "paths_complete": len(complete), "paths_seen": len(retained),
            "paths_with_differences": len(differences),
            "different_fields": sum(len(row["fields"]) for row in differences),
            "compared_fields": len(complete) * len(metrics), "differences": differences,
            "leaders_by_exclusive_cycles": {
                "bt8r_full": [pcs(path) for path in whole_leaders],
                "bt8r_prefix": [pcs(path) for path in retained_leaders],
                "ssa": [pcs(path) for path in ssa_leaders]},
            "leaders_match": whole_leaders == retained_leaders == ssa_leaders}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--capacity", type=int, default=134 * 1024)
    args = parser.parse_args()
    if args.capacity < 0:
        parser.error("capacity must be nonnegative")
    rows = [evaluate(args.root.resolve(), workload, args.capacity)
            for workload in ("crc32", "slre", "picojpeg")]
    print(json.dumps({"capacity_bytes": args.capacity, "workloads": rows}, indent=2))


if __name__ == "__main__":
    main()
