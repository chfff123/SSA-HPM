#!/usr/bin/env python3
"""Run or verify one identified long-window trial on the Ubuntu filesystem."""
import argparse
import fcntl
import json
import os
from pathlib import Path
from trials import root, run

p = argparse.ArgumentParser(description=__doc__)
p.add_argument("workload", choices=("crc32", "slre", "picojpeg"))
p.add_argument("model", choices=("stock", "ssa", "bt8r"))
p.add_argument("repetitions", type=int)
p.add_argument("phase", choices=("calibration", "short-reference", "window", "replay"))
a = p.parse_args()
if not 1 <= a.repetitions <= 100000:
    p.error("repetitions must be between 1 and 100000")
if root.stat().st_dev != Path("/").stat().st_dev:
    raise RuntimeError(f"Experiment is outside the Ubuntu root filesystem: {root}")
os.environ["TMPDIR"] = str(root / "tmp")
lock = root / "logs" / f"{a.phase}-{a.workload}-{a.repetitions}-{a.model}.lock"
with lock.open("a") as handle:
    fcntl.flock(handle, fcntl.LOCK_EX)
    case = run(a.workload, a.model, a.repetitions, a.phase)
r = json.loads((case / "receipt.json").read_text())
print(json.dumps(dict(case=str(case), model=a.model, repetitions=a.repetitions,
                      cycles=r["cycles"], wire=r["bytes"], seconds=r["elapsed_seconds"])))
