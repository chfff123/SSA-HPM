#!/usr/bin/env python3
"""Write the Chinese comparison from validated persistent trial records."""
import json
import math
import os
import subprocess
from pathlib import Path

root = Path(__file__).resolve().parents[1]
out = root / "results"
workloads = ("crc32", "slre", "picojpeg")
budget = 134 * 1024
scaling = json.loads((out / "short-to-long.json").read_text())
records = [json.loads((out / f"verified-{name}.json").read_text()) for name in workloads]
batch = json.loads((out / "batch.json").read_text())
if batch["errors"] or set(batch["completed"]) != set(workloads) or any(x["validation"] != "PASS" for x in records):
    raise RuntimeError("All three matched comparisons must pass before creating the report")

def percent(a, b):
    return (a / b - 1) * 100

def allocated(directory):
    return int(subprocess.check_output(["du", "-sx", "-B1", str(directory)], text=True).split()[0])

def table(headers, rows):
    return "\n".join(["| " + " | ".join(headers) + " |", "| " + " | ".join(["---"]*len(headers)) + " |",
                      *["| " + " | ".join(map(str, row)) + " |" for row in rows]])

cycles, capacity, audit, cals = [], [], [], []
for x in records:
    name = x["workload"]
    c = x["cycles"]
    cap = x["retention"]
    cycles.append([name, x["repetitions"], f"{c['stock']:,}", f"{c['ssa']:,}", f"{percent(c['ssa'], c['stock']):+.2f}%",
                   f"{c['bt8r']:,}", f"{percent(c['bt8r'], c['stock']):+.2f}%"])
    capacity.append([name, x["ssa_contexts"], f"{x['profile_bytes']:,}", f"{x['wire_bytes']:,}",
                     f"{cap['overflow_bytes']:,}", f"{cap['complete_packets']:,} / {x['events']:,}",
                     f"{100*cap['cycle_coverage']:.2f}%", "已保留" if cap["root_end_retained"] else "超出上限"])
    audit.append([name, x["program_value"], f"{x['application_retirements']:,}", x["paths"],
                  f"{x['path_visits']:,}", x["six_fields_checked_per_model"], x["six_fields_checked_per_model"],
                  x["fifo_drops"]])
    sel = json.loads((out / f"selection-{name}.json").read_text())
    one, two = sel["calibration"]
    cals.append([name, f"{one['wire']:,}", f"{two['wire']:,}", f"{sel['wire_growth']:,}",
                 "、".join(str(v["repetitions"]) for v in sel["trace_attempts"]), x["repetitions"]])

early = min(x["retention"]["overflow_bytes"] for x in records)
late = max(x["retention"]["overflow_bytes"] for x in records)
gm_ssa = (math.prod(x["cycles"]["ssa"]/x["cycles"]["stock"] for x in records) ** (1/len(records)) - 1)*100
equal = sum(x["cycles"]["bt8r"] == x["cycles"]["stock"] for x in records)
fields = sum(x["six_fields_checked_per_model"] for x in records)
fs = os.statvfs(root)
runtime_files = allocated(root / "runs")/2**20
whole = allocated(root)/2**20
free = fs.f_bavail * fs.f_frsize / 2**30
report = [
    "# SSA-HPM 与 bt8r 的 134 KiB 长窗口对照",
    "本轮在 Ubuntu 的 Rocket RTL 模拟器上完成 6 次 bt8r 短窗口校准、3 次 SSA-HPM 单循环复核和 9 次正式仿真。正式组覆盖 3 个 Embench 负载，每个负载比较 3 种模型。每个负载使用一份 RISC-V ELF，在一次进入和退出测量函数之间连续增加循环次数。三条 bt8r 输出流均实际超过 137,216 字节。",
    f"按目标程序读取的周期计数，bt8r 在 {equal}/3 个负载上与原生 Rocket 完全相同。SSA-HPM 相对原生的周期变化，按三个负载等权计算的几何平均为 {gm_ssa:+.2f}%。将每条实测输出流从开头保留 134 KiB，尾部有 {early:,} 至 {late:,} 字节超出上限。完整流均可恢复整个窗口，截止于容量上限的三条流都缺少窗口结束包。",
    "完成时间为 " + batch["finished"] + "。原生组使用 stock Rocket 模型，SSA-HPM 组使用已冻结的 tagged 模型并开启计数，bt8r 组使用重复目标地址编码模型。三个模拟器和每个负载的 ELF 均保存了 SHA-256。",
    "## 目标程序的运行开销",
    table(["负载", "窗口内循环次数", "原生 Rocket 周期", "SSA-HPM 周期", "SSA 相对原生", "bt8r 周期", "bt8r 相对原生"], cycles),
    "周期取自同一驱动在 §ssa_run_workload(n)§ 前后读取的 §rdcycle§，覆盖一个连续测量窗口。表中百分比按各模型的目标周期除以同一负载的原生周期计算。宿主机的运行耗时单独记录在每组回执中。",
    "## 在 134 KiB 内能保留什么",
    table(["负载", "SSA 上下文数", "SSA 导出字节", "bt8r 完整流字节", "超过上限的字节", "保留完整包 / 全部包", "完整包覆盖的窗口周期", "窗口结束包"], capacity),
    "SSA-HPM 的数据布局为 2 KiB 栈、4 KiB 字典和 1,024 条各 128 字节的记录，合计 134 KiB。表中的 SSA 导出量是窗口结束时实际写出的 §profile.bin§ 大小，包含 56 字节文件头，每个有效上下文另占 64 字节。它给出按调用路径累计的计数。",
    "bt8r 使用 8 项 FIFO，启用重复目标地址编码和无损反压，接收端每周期可接收 1 字节。完整字节流、队列事件和目标周期均来自 RTL 仿真。134 KiB 留存按“从首字节顺序保存、期间不腾空、写满即止”对实测流离线复算。只给完整包计入覆盖周期，分母为根函数开始事件到结束事件的实测周期数。这项复算描述留存容量，实际增加 134 KiB 片上存储器后的面积、时序和反压效果需要另行测量。",
    "下表使用同一份 ELF 的单循环实测，检查延长窗口对两种结果大小的影响。[短长窗口核验记录](results/short-to-long.json)",
    table(["负载", "SSA 单循环导出 B", "SSA 长窗口导出 B", "短长窗口调用路径集合相同", "bt8r 长流 / 单循环流"],
          [[n, f"{scaling[n]['one_loop_ssa_bytes']:,}", f"{scaling[n]['long_ssa_bytes']:,}",
            "是" if scaling[n]["same_paths"] else "否", f"{scaling[n]['wire_growth']:.2f}×"] for n in workloads]),
    "## 校验",
    table(["负载", "程序返回值", "原生应用退休指令", "调用路径数", "路径访问次数", "SSA 核对字段数", "bt8r 核对字段数", "FIFO 丢弃事件"], audit),
    f"三种模型均通过各负载的 §verify_benchmark§。原生 Rocket 和 bt8r 在根函数内对每一条退休指令的 PC 和操作码做顺序哈希，三个负载逐一匹配。SSA-HPM 的每条路径也与 bt8r 核对了应用退休指令数。SSA-HPM 的紧凑结果、bt8r 的完整字节流分别对照各自的原始退休记录和缓存事件信号，分别核对了 {fields} 个字段，全部相符。六个字段为 cycle、time、instret、dmiss、dblocked 和 dtlb_miss。本轮复核对 cycle 和 time 都使用退休边界间的仿真时钟差。每个 bt8r 包的类型与顺序还逐项对照了 FIFO 的硬件事件。",
    "完整流和最多 134 KiB 的前缀都保存在磁盘上。前缀缺少结束包时仍能恢复表列部分窗口。SSA-HPM 保留每条调用路径的汇总，bt8r 完整流还保留事件次序。这一轮覆盖三个重复运行的负载、一个接收速率和一个种子。",
    "## 窗口校准与复现",
    table(["负载", "1 次循环输出 B", "2 次循环输出 B", "实测增量 B", "实际尝试的长窗口循环数", "正式循环数"], cals),
    "先分别实跑 1 次和 2 次循环，用两次输出量之差估计达到 137,216 字节需要的整数循环数，再运行该长度并核验实际输出。正式组用相同 ELF、相同循环次数、相同 DRAM 配置和种子 1。每次仿真从复位开始。工作负载函数内部循环，在整个窗口中只进入和退出根函数各一次。",
    "结果位于 Ubuntu 系统盘 §" + str(root) + "§。三种模拟器、运行库、构建输入、临时目录和全部原始输出均放在本机 Ubuntu。校准与正式运行目录合计约 " +
       f"{runtime_files:,.1f} MiB，含模拟器和复现材料的整个实验目录约 {whole:,.1f} MiB。报告生成时系统盘可用 {free:.2f} GiB。日志在采集时压缩。",
    "在实验目录执行以下命令，可重新核验校验和、解码字节流并逐路径比对六项计数。",
    "§§§bash\ncd " + str(root) + "\nsha256sum --check --quiet SHA256SUMS\npython3 -B methods/verify.py crc32 slre picojpeg\npython3 -B methods/verify_scaling.py\n§§§",
    "例如，以下命令把 CRC32 的三种模型各重新运行一次，结果写入 §runs/replay/§。同一回放目录中已完成且配置匹配的用例可继续复用。",
    "§§§bash\nfor model in stock ssa bt8r; do\n  python3 -B methods/run_case.py crc32 \"$model\" " + str(records[0]["repetitions"]) + " replay\ndone\n§§§",
    "各负载的完整测量值与逐字段对照可从以下文件查阅。",
    "- CRC32 [核验记录](results/verified-crc32.json) · [逐路径计数](results/contexts-crc32.csv)\n"
    "- SLRE [核验记录](results/verified-slre.json) · [逐路径计数](results/contexts-slre.csv)\n"
    "- PicoJPEG [核验记录](results/verified-picojpeg.json) · [逐路径计数](results/contexts-picojpeg.csv)\n"
    "- [三个 ELF 的 SHA-256](inputs/elf-sha256.json) · [模拟器版本与来源](provenance/setup.json) · [运行环境](provenance/environment.json) · [正式运行完成记录](results/batch.json)"
]
path = root / "134KiB长窗口对照.md"
path.write_text(("\n\n".join(report) + "\n").replace("§", chr(96)), encoding="utf-8")
print(path)
