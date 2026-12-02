#!/usr/bin/env python3
"""Calibrate each continuous window and collect its three matched hardware runs."""
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime
from pathlib import Path
import fcntl
import json
import math
import os
import subprocess
import sys
import threading

root = Path(__file__).resolve().parents[1]
budget = 134 * 1024
workloads = ("crc32", "slre", "picojpeg")
slots = threading.BoundedSemaphore(4)
log_lock = threading.Lock()
def message(*parts):
    with log_lock:
        print(datetime.now().astimezone().isoformat(timespec="seconds"), *parts, flush=True)

def case(w, model, n, phase):
    with slots:
        message("start", w, model, n, phase)
        cmd = [sys.executable, "-B", str(root / "methods/run_case.py"), w, model, str(n), phase]
        proc = subprocess.run(cmd, text=True, capture_output=True, cwd=root)
    if proc.returncode:
        raise RuntimeError(f"{w} {model} n={n} {phase}: {proc.stderr[-2400:]} {proc.stdout[-400:]}")
    data = json.loads(proc.stdout)
    message("pass", w, model, n, phase, "cycles", data["cycles"], "wire", data["wire"])
    return data

def workload(w):
    with ThreadPoolExecutor(max_workers=3) as pool:
        f1 = pool.submit(case, w, "bt8r", 1, "calibration")
        f2 = pool.submit(case, w, "bt8r", 2, "calibration")
        short_ssa = pool.submit(case, w, "ssa", 1, "short-reference")
        one, two = f1.result(), f2.result()
        short_ssa.result()
    slope = two["wire"] - one["wire"]
    if slope <= 0:
        raise ValueError(f"No measured wire growth for {w}")
    n = max(2, 1 + math.ceil((budget - one["wire"]) / slope))
    attempts = []
    while True:
        trace = case(w, "bt8r", n, "window")
        attempts.append({"repetitions": n, "wire": trace["wire"]})
        if trace["wire"] >= budget:
            break
        n += max(1, math.ceil((budget - trace["wire"]) / slope))
    with ThreadPoolExecutor(max_workers=2) as pool:
        f0 = pool.submit(case, w, "stock", n, "window")
        fs = pool.submit(case, w, "ssa", n, "window")
        native, ssa = f0.result(), fs.result()
    result = {"workload": w, "budget": budget, "repetitions": n, "calibration": [one, two],
              "wire_growth": slope, "trace_attempts": attempts,
              "final": {item["model"]: str(Path(item["case"]).relative_to(root)) for item in (native, ssa, trace)}}
    (root / "results" / f"selection-{w}.json").write_text(json.dumps(result, indent=2) + "\n")
    return result

def main():
    with (root / "logs/batch.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        os.environ["TMPDIR"] = str(root / "tmp")
        outcomes, errors = {}, {}
        with ThreadPoolExecutor(max_workers=len(workloads)) as pool:
            tasks = {pool.submit(workload, w): w for w in workloads}
            for f in as_completed(tasks):
                w = tasks[f]
                try:
                    outcomes[w] = f.result()
                except Exception as e:
                    errors[w] = repr(e)
                    message("ERROR", w, repr(e))
        receipt = {"finished": datetime.now().astimezone().isoformat(), "completed": sorted(outcomes), "errors": errors}
        (root / "results/batch.json").write_text(json.dumps(receipt, indent=2) + "\n")
        if errors:
            sys.exit(1)
        message("all nine matched trials passed")
if __name__ == "__main__":
    main()
