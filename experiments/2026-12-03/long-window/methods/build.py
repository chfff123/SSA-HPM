#!/usr/bin/env python3
"""Rebuild one shared ELF per workload from the frozen Embench and harness sources."""
import hashlib
import json
import os
import subprocess
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sources = root / "sources"
tools = Path.home() / "chipyard/.conda-env/riscv-tools/bin"
compiler = tools / "riscv64-unknown-elf-gcc"
nm = tools / "riscv64-unknown-elf-nm"
os.environ["TMPDIR"] = str(root / "tmp")
manifest = {}
for name in ("crc32", "slre", "picojpeg"):
    out = root / "inputs" / name
    baseline = json.loads((root / "provenance" / f"build-{name}.json").read_text())
    flags = [flag for flag in baseline[0][1:baseline[0].index("-c")] if not flag.startswith("-I")]
    bench = sources / "embench/src" / name
    include = [f"-I{sources / 'embench/support'}", f"-I{bench}", f"-I{sources}"]
    inputs = [(sources / "pair-window.c", "driver.o"), (sources / "software_hooks.c", "hooks.o"),
              (bench / "window_adapter.c", "plain-0.o")]
    if name == "picojpeg":
        inputs.append((bench / "libpicojpeg.c", "plain-1.o"))
    inputs.append((sources / "embench/support/beebsc.c", "plain-2.o" if name == "picojpeg" else "plain-1.o"))
    commands = [[str(compiler), *flags, *include, "-c", str(f), "-o", obj] for f, obj in inputs]
    link = sources / "link"
    objects = ["driver.o", *[o for _, o in inputs if o.startswith("plain-")], "hooks.o"]
    commands.append([str(compiler), *flags, *include, "-nostartfiles", "-static", "-T", str(link / "htif.ld"),
                     str(link / "crt0.o"), *objects, "-Wl,--start-group", "-lm", "-lc_nano",
                     str(link / "libgloss_htif.a"), "-lgcc", "-Wl,--end-group", "-o", "plain.elf"])
    with (out / "build.log").open("wb") as log:
        for args in commands:
            subprocess.run(args, cwd=out, stdout=log, stderr=subprocess.STDOUT, check=True)
    (out / "plain.symbols").write_bytes(subprocess.check_output([str(nm), "-S", "-n", "plain.elf"], cwd=out))
    (out / "build.json").write_text(json.dumps(commands, indent=2) + "\n")
    manifest[name] = hashlib.sha256((out / "plain.elf").read_bytes()).hexdigest()
(root / "inputs/elf-sha256.json").write_text(json.dumps(manifest, indent=2) + "\n")
print(json.dumps(manifest))
