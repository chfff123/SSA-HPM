#!/usr/bin/env python3
import argparse
import csv
import json
import struct
import sys
from dump_abi import callee_pc, graph_issues, validate_layout


HEADER_FIELDS = [
    "version",
    "xlen",
    "sc_base",
    "region_low",
    "total_bytes",
    "stack_bytes",
    "dict_bytes",
    "hpe_records_bytes",
    "hpe_record_bytes",
    "hpe_record_num",
    "nextfree",
    "hpe_valid_off",
    "hpe_callee_off",
    "hpe_parent_off",
    "hpe_next_off",
    "hpe_cycle_off",
    "hpe_time_off",
    "hpe_instret_off",
    "hpe_dmiss_off",
    "hpe_dblocked_off",
    "hpe_dtlb_miss_off",
]

HEADER_STRUCT = struct.Struct("<8s" + "Q" * len(HEADER_FIELDS))
DICT_BUCKETS = 1024
STACK_DEPTH = 256


def u32(buf, off):
    return struct.unpack_from("<I", buf, off)[0]


def u64(buf, off):
    return struct.unpack_from("<Q", buf, off)[0]


def parse_header(data):
    if len(data) < HEADER_STRUCT.size:
        raise ValueError("dump is smaller than header")
    values = HEADER_STRUCT.unpack_from(data, 0)
    magic = values[0]
    if magic != b"SSAHPMD1":
        raise ValueError(f"bad magic: {magic!r}")
    header = dict(zip(HEADER_FIELDS, values[1:]))
    header["magic"] = magic.decode("ascii")
    header["header_bytes"] = HEADER_STRUCT.size
    return header


def parse_records(header, payload):
    hpe_bytes = header["hpe_records_bytes"]
    rec_bytes = header["hpe_record_bytes"]
    nextfree = min(header["nextfree"], header["hpe_record_num"] + 1)
    records = []

    for rid in range(1, nextfree):
        off = hpe_bytes - rid * rec_bytes
        if off < 0 or off + rec_bytes > len(payload):
            break
        record = {
            "selfSC": rid,
            "addr": header["region_low"] + off,
            "valid": u64(payload, off + header["hpe_valid_off"]),
            "callee46": u64(payload, off + header["hpe_callee_off"]),
            "parentSC": u64(payload, off + header["hpe_parent_off"]),
            "nextSC": u64(payload, off + header["hpe_next_off"]),
            "cycle": u64(payload, off + header["hpe_cycle_off"]),
            "time": u64(payload, off + header["hpe_time_off"]),
            "instret": u64(payload, off + header["hpe_instret_off"]),
            "dmiss": u64(payload, off + header["hpe_dmiss_off"]),
            "dblocked": u64(payload, off + header["hpe_dblocked_off"]),
            "dtlb_miss": u64(payload, off + header["hpe_dtlb_miss_off"]),
        }
        record["callee_pc"] = callee_pc(record["callee46"])
        records.append(record)
    return records


def parse_dict(header, payload):
    hpe_bytes = header["hpe_records_bytes"]
    dict_bytes = header["dict_bytes"]
    dict_base = hpe_bytes
    heads = {}
    for bucket in range(DICT_BUCKETS):
        off = dict_base + dict_bytes - (bucket + 1) * 4
        if off < dict_base or off + 4 > len(payload):
            break
        head = u32(payload, off)
        if head:
            heads[bucket] = head
    return heads


def parse_stack(header, payload):
    hpe_bytes = header["hpe_records_bytes"]
    dict_bytes = header["dict_bytes"]
    stack_bytes = header["stack_bytes"]
    stack_base = hpe_bytes + dict_bytes
    entries = []
    for slot in range(STACK_DEPTH):
        off = stack_base + stack_bytes - (slot + 1) * 8
        if off < stack_base or off + 8 > len(payload):
            break
        value = u64(payload, off)
        if value:
            entries.append({
                "slot": slot,
                "raw": value,
                "parentSC": value & ((1 << 18) - 1),
                "callee46": value >> 18,
            })
    return entries


def attach_buckets(records, heads, max_walk=1024):
    by_id = {r["selfSC"]: r for r in records}
    for r in records:
        r["buckets"] = []

    warnings = []
    for bucket, head in sorted(heads.items()):
        rid = head
        seen = set()
        steps = 0
        while rid:
            if rid in seen:
                warnings.append(f"bucket {bucket}: cycle at record {rid}")
                break
            if steps >= max_walk:
                warnings.append(f"bucket {bucket}: chain exceeds {max_walk} records")
                break
            seen.add(rid)
            rec = by_id.get(rid)
            if rec is None:
                warnings.append(f"bucket {bucket}: invalid record id {rid}")
                break
            rec["buckets"].append(bucket)
            rid = rec["nextSC"]
            steps += 1
    return warnings


def write_csv(path, records):
    fields = [
        "selfSC", "parentSC", "callee46", "callee_pc", "nextSC", "valid",
        "cycle", "time", "instret", "dmiss", "dblocked", "dtlb_miss",
        "addr", "buckets",
    ]
    with open(path, "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for r in records:
            row = dict(r)
            row["buckets"] = ";".join(str(x) for x in r.get("buckets", []))
            w.writerow({k: row.get(k, "") for k in fields})


def main():
    ap = argparse.ArgumentParser(description="Parse SSA-HPM software-context dump")
    ap.add_argument("dump")
    ap.add_argument("--json", dest="json_path")
    ap.add_argument("--csv", dest="csv_path")
    ap.add_argument("--strict", action="store_true", help="reject invalid or unreachable dictionary entries")
    ap.add_argument("--show-zero", action="store_true")
    args = ap.parse_args()

    data = open(args.dump, "rb").read()
    header = parse_header(data)
    payload = data[header["header_bytes"]:]
    validate_layout(header, len(payload))

    records = parse_records(header, payload)
    heads = parse_dict(header, payload)
    stack = parse_stack(header, payload)
    warnings = attach_buckets(records, heads, max_walk=8) + graph_issues(records)
    if warnings and args.strict:
        raise ValueError("; ".join(warnings))

    shown = records if args.show_zero else [r for r in records if r["valid"] != 0]
    totals = {
        "cycle": sum(r["cycle"] for r in shown),
        "time": sum(r["time"] for r in shown),
        "instret": sum(r["instret"] for r in shown),
        "dmiss": sum(r["dmiss"] for r in shown),
        "dblocked": sum(r["dblocked"] for r in shown),
        "dtlb_miss": sum(r["dtlb_miss"] for r in shown),
    }

    print(f"file: {args.dump}")
    print(f"version: {header['version']} xlen: {header['xlen']}")
    print(f"sc_base: 0x{header['sc_base']:016x}")
    print(f"region_low: 0x{header['region_low']:016x}")
    print(f"nextfree: {header['nextfree']} records_present: {len(shown)}")
    print(f"nonzero_dict_buckets: {len(heads)} nonzero_stack_slots: {len(stack)}")
    print("totals:", " ".join(f"{k}={v}" for k, v in totals.items()))
    if warnings:
        print("warnings:")
        for warning in warnings:
            print(f"  {warning}")

    print()
    print("selfSC parentSC callee46 nextSC cycle time instret dmiss dblocked dtlb_miss buckets")
    for r in shown:
        buckets = ",".join(str(x) for x in r.get("buckets", []))
        print(
            f"{r['selfSC']} {r['parentSC']} 0x{r['callee46']:011x} {r['nextSC']} "
            f"{r['cycle']} {r['time']} {r['instret']} {r['dmiss']} "
            f"{r['dblocked']} {r['dtlb_miss']} {buckets}"
        )

    if args.csv_path:
        write_csv(args.csv_path, shown)
    if args.json_path:
        with open(args.json_path, "w") as f:
            json.dump({
                "header": header,
                "totals": totals,
                "records": shown,
                "dict_heads": heads,
                "stack_entries": stack,
                "warnings": warnings,
            }, f, indent=2)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"error: {e}", file=sys.stderr)
        sys.exit(1)
