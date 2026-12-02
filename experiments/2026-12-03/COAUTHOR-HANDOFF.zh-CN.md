# SSA-HPM 共同作者交接稿

2026 年 12 月 3 日。主实现是 `tagged`，硬件优化以 `precise` 为基线。用于写论文的源码和实验数据固定在 GitHub 发布标签 `experiments-2026-12-03`。

## 1. 我们现在做成了什么

SSA-HPM 给单核、单退休的 RV64 Rocket 加入了按**机器调用路径**累计硬件事件的能力。假设函数 C 分别由 A 和 B 调用，`A → C` 和 `B → C` 各有一条记录。同一父路径内跳到 C 的多个调用点共享记录。调用或返回退休时，硬件结算刚结束的执行区间。进入子调用后，事件归子路径，因此每行给出该路径的独占计数。六个字段是周期、时间、退休指令、数据缓存 acquire 事件、数据缓存阻塞周期和数据 TLB 未命中。最新版实验的周期和时间取自同一核心时钟。

| 版本 | 做了什么 | 在论文里怎么用 |
| --- | --- | --- |
| `stock` | 原生 Rocket | 给面积和目标周期开销提供分母 |
| `precise` | 修正退休边界，按栈深保留四个近期调用边绑定 | 评估后续硬件优化的起点 |
| `pointer` | 用 2 位表项号代替重复保存的 46 位活动目标地址 | 分析地址状态缩减，以及 `tagged` 增加标签的成本 |
| `tagged` | 为两组暂存计数器分别保存 11 位上下文编号 | 论文主实现 |
| `bt8`、`bt8r` | 在同一 Rocket 上发送边界事件和计数增量，后者可以省略重复调用目标地址 | 评估输出带宽、留存和重建成本的硬件对照 |

`tagged` 在调用或返回退休时，为**即将离开的上下文**选择已有同编号的暂存组，或占用空组。索引在退休当拍确定，下一拍把事件写入该组。两组都满且编号均不匹配，或暂存增量接近安全上限时，进入监控 ROM 做 64 位结算。这个改动让热点在少数上下文间切换时可以继续累加，降低进 ROM 的频率。

目标内存预留 2 KiB 栈、4 KiB 字典和 1,024 × 128 B 的记录区，合计 **134 KiB**。实验驱动在窗口结束后导出的紧凑快照为 **56 B 文件头 + 每条有效路径 64 B**。空间耗尽或字典链异常通过状态 CSR 报告，完整性主张限于采集成功的窗口。写方法时把目标内存预留、文件大小和物理面积分别交代。

一个可直接用来讲方法的例子是长窗口 CRC32。`ssa_run_workload → benchmark_body → rand_beebs` 被访问 27,648 次，该路径累计 359,424 条独占退休指令。用 SSA 快照、其原始退休轨迹和 bt8r 完整流都能核对这项计数。整个窗口共有四条路径，紧凑快照只有 312 B。访问次数来自独立重建，快照行保存父编号、入口编码和六项计数。

## 2. 已完成的实验和可写结论

### 计数正确性与硬件成本

最小用例最早能生成 dump，但退休轨迹查出了边界归属偏差。`f2` 和 `f3` 的退休计数分别从 1,029 和 837 修正为 983 和 814，与独立轨迹相符。新版三项长窗口各自用退休 PC、操作码和缓存事件信号做独立参考。SSA 快照和 bt8r 完整流各自通过了 39 条路径上的 **234 个字段核验**。此外，暂存组分配和累加逻辑做了局部归纳检查，生成 ROM 做了 3,024 组指令级状态检查。

这里的“精确”针对被监测的那一次执行。监测会改变时序及缓存活动。例如单独的开启和关闭监测对照中，SLRE 逐路径独占周期绝对差之和占原生总周期 3.54%，数据缓存阻塞周期的对应比例是 8.00%。

| 实现 | 布线后执行核标准单元面积（µm²） | 相对原生 |
| --- | ---: | ---: |
| stock | 84,108 | 基线 |
| precise | 127,721 | +51.85% |
| pointer | 121,214 | +44.12% |
| tagged | 122,817 | +46.02% |
| bt8 | 95,534 | +13.58% |
| bt8r | 96,788 | +15.08% |

这些面积来自 Nangate45 典型角、5 ns 目标的匹配布线流程。`tagged` 相对 `precise` 省 **4,904 µm²（3.84%）**。独立监控 ROM 为 2,626 µm²，按独立模块报告。整芯片面积、核外接收器与硅片功耗仍缺实测。

在设计演进使用的 22 项 Embench 驱动中，`precise`、`pointer`、`tagged` 相对原生的几何平均周期开销分别为 **31.00%、29.52%、26.63%**。`tagged` 比 `precise` 平均少用 3.34% 的目标周期，81 个可比较的配置窗口中，66 个更快、15 个持平。相对 `pointer`，写回例程进入次数从 8,308 降到 5,327，减少 35.88%。消融版去掉了有待写数据时的跨边复用，SLRE 为 70,558 周期，完整 `tagged` 为 59,170 周期，`pointer` 为 70,467 周期。这个对照可用来解释机制。写回进入次数与访存次数应分别计量。

### 跟踪带宽和 134 KiB 长窗口

换成与跟踪器共用的驱动后，`bt8` 在每周期可接收 1 B 时，22 个程序的目标周期都与原生相同，`tagged` 的几何平均开销为 **27.06%**。单次运行按程序比文件大小，有 9 项 SSA 更小、13 项跟踪更小。把接收机会降为每 64 周期 1 B，启用地址复用且无损回压的 `bt8r` 在 CRC32、SLRE、picojpeg 的目标周期分别为 SSA 的 **16.76×、3.84×、2.65×**。26.63% 来自设计演进实验，27.06% 来自同核跟踪实验。写正文时各自使用对应的分母和驱动。

| 长窗口负载 | 循环次数 | 原生与 bt8r 各自周期 | tagged 周期 | SSA 快照 B | bt8r 完整流 B |
| --- | ---: | ---: | ---: | ---: | ---: |
| CRC32 | 27 | 748,837 | 760,296 | 312 | 138,597 |
| SLRE | 58 | 1,551,493 | 3,032,098 | 1,016 | 137,476 |
| picojpeg | 6 | 4,352,582 | 6,257,568 | 1,336 | 149,311 |

每个负载的三种模型使用同一 ELF、DRAM 配置和种子。长窗口固定每周期可接收 1 B。`tagged` 的三项几何平均开销为 **41.82%**，SLRE 为 **95.43%**。这组测量从单次进入根函数开始，内部反复执行，最后退出一次。延长窗口后，每个负载的路径集合稳定，SSA 导出的文件大小保持不变。bt8r 完整流保留事件顺序，三个窗口的 FIFO 都没有丢包。

把 bt8r 的实测流**离线截到最早的 134 KiB**后，三个前缀仍看见全部 39 条路径，但 22 条路径至少有一项累计值改变，共 68/234 个字段出现差异，且三个前缀都缺少窗口结束包。每个负载的独占周期第一热点仍一致。这支持长窗口累计值的完整性。有限片上存储器的实际面积、写满反压和搬运成本仍需单独实现和测量。

### 路径信息怎样影响软件优化

- **littlefs。** 函数汇总指向 `memcpy`，路径统计另指出目录查找下的 `lfs_bd_crc → lfs_crc`。冻结两项改动后，在留出的 137 B 输入上关闭监测测原生周期。只改复制的读取用 15,466 周期，两项都改用 15,157 周期。在四个操作中，在复制优化上叠加路径指导的改动又省了 0.62%–3.66%。
- **CoreMark。** 函数级、边界跟踪和 SSA 在训练输入上都选中 `core_bench_list` 做唯一一处编译优化。三个留出输入的收益分别为 0.66%、1.00%、0.76%，每个输入上三方打平。长窗口的热点对照也打平。当前证据支持案例中的附加收益，普遍的优化选择优势仍待验证。

## 3. 怎么从 GitHub 下载

1. 在 GitHub 搜索 `chfff123/SSA-HPM`，打开仓库后进入 **Releases**，找到标签为 `experiments-2026-12-03` 的发布。
2. 展开 **Assets**，先下载 `SHA256SUMS`、`01-counter-min.tar.gz`、`12-long-window-134kib.tar.gz`、`12-retention-analysis.tar.gz`。这四个文件就够做下面的最小测试与长窗口核验。源码网页里查看设计，实验包从 Assets 单独下载。
3. 要写硬件成本和同核跟踪部分，再下载 `07-precise-area.tar.gz`、`09-context-banks.tar.gz`、`10-tagged-writeback.tar.gz` 和 `11-boundary-trace.tar.gz`。littlefs 在 `06-context-and-precise.tar.gz`。仓库里的 `experiments/2026-12-03/artifacts.json` 列出了其余实验包。
4. 在 Windows 下载的话，把文件拷到 Ubuntu 自己的主目录下的 `ssa-hpm-repro`。在 Ubuntu 终端用 `mkdir -p ~/ssa-hpm-repro` 建目录。核验脚本需要 Python 3，模拟器需要 x86-64 Ubuntu。把包解压到 Ubuntu 的系统文件系统，后面可用原包重建干净目录。

如果 Ubuntu 已装好 GitHub CLI，可直接下载这四个附件。

```bash
gh release download experiments-2026-12-03 \
  --repo chfff123/SSA-HPM --dir "$HOME/ssa-hpm-repro" \
  --pattern 'SHA256SUMS' --pattern '01-counter-min.tar.gz' \
  --pattern '12-long-window-134kib.tar.gz' \
  --pattern '12-retention-analysis.tar.gz'
```

## 4. 按这个顺序复现

### 第一步，核对下载完整性并解包

```bash
(
  set -e
  cd "$HOME/ssa-hpm-repro"
  sha256sum --check --ignore-missing SHA256SUMS
  tar -xzf 01-counter-min.tar.gz
  tar -xzf 12-long-window-134kib.tar.gz
  tar -xzf 12-retention-analysis.tar.gz
)
```

两个包 12 都解压到同一个父目录。主包提供输入、模型和原始记录，补充包把留存分析脚本和参考结果放进同一个 `12-long-window-134kib` 目录。

### 第二步，从原始 dump 重新生成 CSV 和 JSON

```bash
(
  set -e
  cd "$HOME/ssa-hpm-repro/01-counter-min"
  sha256sum --check --quiet SHA256SUMS
  output=$(mktemp -d)
  python3 -B chipyard/tests/parse_ssa_hpm_dump.py \
    results/counter_min_context.bin \
    --csv "$output/counter.csv" --json "$output/counter.json"
  cmp results/counter_min_test.csv "$output/counter.csv"
  cmp results/counter_min_test.json "$output/counter.json"
)
```

`cmp` 无输出表示文件一致。原始 dump 为 137,392 B，解析出两个上下文。若要从 ELF 真正再生成一份 dump，按包 01 的 `README.md` 配置历史模拟器的 Chipyard 运行库，并在该解压目录执行 `python3 replay.py "$(mktemp -d)/results"`。成功时会在新目录写入 `replay.json`，并核对 dump、CSV 和 JSON。历史仿真首次完整复跑约用了 13 分钟。

### 第三步，复算长窗口的六项计数和留存结果

```bash
(
  set -e
  cd "$HOME/ssa-hpm-repro/12-long-window-134kib"
  sha256sum --check --quiet SHA256SUMS
  python3 -B methods/verify.py crc32 slre picojpeg
  python3 -B methods/verify_scaling.py
  output=$(mktemp)
  python3 -B methods/retention_impact.py > "$output"
  cmp results/retention-impact.json "$output"
)
```

先看 `results/verified-crc32.json`，再看 `results/contexts-crc32.csv`。前者包括 ELF 身份、原生及监测周期和完整流大小，后者逐行对照某条路径的 SSA 快照、SSA 原始事件、bt8r 解码和 bt8r 原始事件。SLRE 与 picojpeg 有同名结构的文件。`results/retention-impact.json` 给出前缀影响，正式运行的原始回执和字节流在 `runs/window/`。

### 第四步，启动预编译的 RTL 模拟器

先复跑单循环 CRC32，检查模拟器和运行库是否就绪。

```bash
cd "$HOME/ssa-hpm-repro/12-long-window-134kib"
python3 -B methods/run_case.py crc32 bt8r 1 replay
```

正常会打印本次回执，目标周期为 **29,930**，追踪流为 **5,243 B**，输出写在 `runs/replay/`。要重新跑论文中的九个正式组合，从同一目录执行下面的命令。已有配置一致的回放可由脚本复用。

```bash
(
  set -e
  for spec in crc32:27 slre:58 picojpeg:6; do
    workload=${spec%:*}
    repetitions=${spec#*:}
    for model in stock ssa bt8r; do
      python3 -B methods/run_case.py "$workload" "$model" "$repetitions" replay
    done
  done
)
```

这里运行的是随包发布的可执行模型。若要由源码重建，在仓库的 `experiments/2026-12-03/hardware/README.md` 找上游版本、补丁和源码安装方式。包 10 含 `tagged` 的构建脚本和源码身份，包 11 含跟踪器集成与构建资料。先按预编译模型路线核对一遍结果，再做源码重建，可分别定位执行环境和构建环境的问题。

## 5. 队友怎么开始写论文

建议先写**方法和实验设置**，再把下面三组正文结果填进去。摘要和引言最后收敛到其中证据最直接的结论。

| 写作段落 | 应回答的问题 | 直接取数的文件 |
| --- | --- | --- |
| 方法 | 退休边界如何划分独占计数，何时走暂存、何时写回，快照如何编码 | 仓库实验目录的 `hardware/tagged/` 与 `long-window/sources/pair-window.c` |
| 结果一，计数正确性 | 边界修正是否有效，最新版六个字段如何独立核对 | 仓库实验目录的 `results/02-counter-boundaries/boundary-before-after.csv`，包 12 的 `results/contexts-*.csv` |
| 结果二，硬件成本与带宽 | 相对 precise 省多少面积和周期，跟踪何时更快，何时受回压 | 包 07 的 `results/physical-closed45.csv` 中 `matched / eco45` 行，包 10 的 `results/natural.csv`、`results/tagged-core.json`，包 11 的 `results/natural.csv`、`results/address-reuse.csv` |
| 结果三，长窗口与软件决策 | 留存预算改变哪些路径累计值，优化收益是否改变 | 包 12 的 `results/verified-*.json`、`results/retention-impact.json`，包 06 的 `results/fs-case.csv`，包 11 的 `results/held-out.csv` |

实验设置写清每组的基线、工作负载、目标计时窗口、解码或验证方式以及物理流程。对速度的比较用目标程序的周期，宿主机仿真用时另计。PPA 表用同一物理流程，以 84,108 µm² 作匹配组原生分母。讨论总采集延迟时还要考虑 SSA 导出和跟踪排空。长窗口表注明三个工作负载、单一接收速率和种子，以及 134 KiB 的离线截取口径。

引言可以围绕一个问题写。**在调用路径反复出现、而持续导出或留存资源有限的场景，能否在核内保住完整逐路径累计值，并量化它的代价？** 相关工作区分调用上下文树、软件插桩、FirePerf 和 RISC-V E-Trace。我们可实证的贡献是把退休边界归属、带标签的暂存和有界写回放进 Rocket，并用同核跟踪对照量出面积、应用周期及留存完整性的取舍。

定稿时保留两项观察。接收带宽充足时，轻量跟踪在这 22 项上的运行开销更小。littlefs 显示路径信息可补充一项软件优化，但 CoreMark 和长窗口热点都给出了打平结果。若想把“更容易选出有效优化”也写成主贡献，还缺一个自然阶段变化的独立应用，在等带宽、等留存预算下做选点，并在留出输入上关掉监测比较原生收益。现有实验可先把论文主张落在计数完整性和系统代价上。
