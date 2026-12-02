# SSA-HPM 共同作者交接稿

2026 年 12 月 3 日。主实现为按调用上下文写回的 `tagged` 版。下文引用的代码、表格和原始文件均对应发布版本 `experiments-2026-12-03`。11 月的 `precise` 版是判断后续优化成效的基线。[12 组实验目录][目录] · [冻结的代码与数据][发布]

## 这项工作回答什么问题

程序反复经过同一条调用路径时，怎样在一颗正在运行的处理器上，保留整个观测窗口的逐路径硬件计数？SSA-HPM 在 Rocket 核内识别已经退休的机器调用和返回，把六项指标累计到当前路径，结束时导出每条有效路径的一行结果。另一条可行路线是把边界事件及其增量依次送出，交给接收端恢复调用栈。后者还保留事件的先后顺序。两种实现的取舍，取决于接收带宽、需要保留的窗口长度，以及应用能承受的监测开销。[计数和写回实现][硬件] · [边界跟踪 RTL][跟踪RTL]

**建议把主结果写成这项取舍。** 在公平的同核对照里，快速接收时，8 项跟踪器在 22 个程序上都复现了原生周期。把输出机会收紧至每 64 周期 1 字节，启用重复地址编码的跟踪器又在三个指定负载上都比 SSA-HPM 慢。长窗口实验回答了访问次数增加、路径集合稳定的情形。此时，SSA-HPM 保住了完整的累计值，付出的代价是更大的执行核和更长的程序运行时间。[同核主表][主表] · [带宽实验][跟踪包] · [长窗口报告][长窗]

## 机器怎样得到一行路径计数

1. **调用路径。** 用父上下文编号和被调函数入口地址标识一条边。相同入口出现在不同父路径下会分成两条记录，同一父路径内多个调用点跳到同一入口则合并。每次在调用或返回边界结算当前区间，子调用期间的工作计入子路径，因而各行给出独占计数。结论对应支持的 RV64 机器调用约定，源代码中的内联和尾调用会改变可观察的调用树。[调用识别与路径切换][Rocket]
2. **核内暂存。** `precise` 按栈深保留四项近期调用边。`pointer` 用两位表项号取代重复保存的活动目标地址。`tagged` 再给已有的两组暂存计数器各加一个 11 位上下文编号。调用或返回退休时，硬件为即将离开的上下文选择同编号的组或空组，下一拍把事件记入选中的组。两组已满且新编号不匹配、计数接近安全上限等情况进入 ROM，合并暂存值并写回 64 位记录。频繁在少数上下文间切换的程序由此可以少进写回例程。[组的分配与累加][CSR] · [写回指令生成][ROM]
3. **计数字段和输出。** 六个字段为周期、时间、退休指令、数据缓存 acquire 事件、数据缓存阻塞周期、数据 TLB 未命中。此 Rocket 配置中周期与时间同源。目标内存预留 2 KiB 栈、4 KiB 字典和 1,024 个 128 B 记录槽，共 134 KiB。实验驱动输出紧凑快照时，文件大小为 `56 + 64 × 有效路径数` 字节。栈满、记录槽耗尽或字典链异常时，硬件通过状态 CSR 标记采集失败。完整快照的结论适用于采集有效且记录可容纳的窗口。[输出驱动][格式] · [数据布局与测量口径][长窗]

**用 CRC32 读一行真实结果。** 在 27 次循环的窗口中，`ssa_run_workload → benchmark_body → rand_beebs` 被访问 27,648 次，路径的独占退休指令累计为 359,424 条。SSA 快照、SSA 原始退休记录、bt8r 完整流和 bt8r 原始记录对这项计数一致。这个窗口共有四条路径，因此导出 312 B。表里的访问次数来自独立重建，紧凑快照每行实际写入父编号、入口编码和六个计数。[逐路径 CSV][样例] · [文件格式][格式]

## 正确性以哪次执行为准

早期 `counter_min_test` 能稳定生成并解析 dump，但核对提交轨迹后，发现 `f2`、`f3` 的原始退休数是 1,029、837，轨迹给出的值是 983、814。边界修正后，两项分别回到 983 和 814。发布归档时还从解压后的历史模拟器重跑了原始版本，重新生成的 137,392 B dump 和解析后的 CSV、JSON 均与原件逐字节一致。前一项检验计数语义，后一项检验历史实验能否复现。[修正前后原始表][边界] · [发布复跑记录][发布]

最新版的长窗口核验，从退休的 PC、操作码和缓存事件信号另建调用栈，再与 SSA 快照及 bt8r 解码结果各自逐字段核对。三个负载共 39 条路径，每种监测模型核对了 234 项，全部一致。原生与 bt8r 还逐条核对了窗口内应用退休指令的 PC 和操作码顺序。**“精确”指还原该次执行自身的事件。** 在另一组开启及关闭监测的短窗对照中，SLRE 的逐路径独占周期绝对差之和占原生总周期 3.54%，数据缓存阻塞周期的相应差异为 8.00%。监测本身会改变时序和缓存行为。[长窗口核验][核对程序] · [原始计数重建][原始重建] · [包 10 的 `results/native-errors.csv`][标签包]

对实现边界还有两份可审计的证据。暂存组分配与累加逻辑通过复位和单步归纳检查，故意交换组选取时出现反例。由生成 ROM 解出的指令与独立记录模型核对了 3,024 组输入，其中 432 组涉及满两组时出现第三个上下文。形式证明的范围是提取出的分配与累加逻辑。包 10 的 `results/tagged-allocator-proof.json` 和 `results/tagged-rom-contract.json` 保存了结果。[包 10 原始证据][标签包]

## 面积和运行开销怎样变化

面积采用单核 Rocket 执行核在 Nangate45 典型角、5 ns 目标下的详细布线标准单元面积。这里使用同流程时序修复后的原生和 `precise` 数据，即包 07 的 `results/physical-closed45.csv` 中 `matched / eco45` 行。早期文档出现的 50.26% 来自另一组布线记录。下表各百分比统一以 **84,108 µm²** 为分母。[物理原始表所在包][面积旧] · [地址索引版][指针面积] · [tagged 版][标签面积] · [bt8r 版][增强跟踪面积]

| 实现 | 执行核面积（µm²） | 相对原生增加 | 用途 |
| --- | ---: | ---: | --- |
| 原生 Rocket | 84,108 | — | 面积和原生周期分母 |
| precise | 127,721 | 51.85% | 精确计数的起始版本 |
| pointer | 121,214 | 44.12% | 较小的 SSA 执行核 |
| tagged | 122,817 | 46.02% | 本文主实现 |
| bt8 | 95,534 | 13.58% | 8 项 FIFO 基础边界编码 |
| bt8r | 96,788 | 15.08% | 8 项 FIFO，复用最近调用目标地址 |

`tagged` 相对 `precise` 节省 **4,904 µm²（3.84%）**，相对 `pointer` 多用 **1.32%** 的执行核面积。`tagged` 提取后的建立和保持裕量分别为 +0.570 ns、+0.079 ns，布线 DRC 为零。单独实现的 SSA 监控 ROM 为 2,626 µm²。目标内存、跟踪接收端和核外接口分别核算，整芯片、硅片功耗和其他工艺角仍待测量。[tagged 布线记录][标签面积] · [包 10 的 `results/tagged-rom.json`][标签包]

**回答“优化之后有没有更慢”时，用包 10 的同驱动配对。** 22 个常规 Embench 按程序等权取周期比的几何平均，相对原生的开销依次为 `precise` **31.00%**、`pointer` **29.52%**、`tagged` **26.63%**。`tagged` 相对 `precise` 的目标周期几何平均下降 **3.34%**。97 组配对配置中有 81 个可比目标周期窗口，66 个更快、15 个持平。换成 `pointer` 作分母，22 个常规应用中有 16 个更快、6 个更慢，几何平均下降 2.23%。81 个窗口含同一程序的不同编译或采集配置。[逐窗口 precise 对照][逐窗] · [逐窗口 pointer 对照][指针对照] · [包 10 的 `results/natural.csv`][标签包]

**机制收益可用写回次数和消融解释。** 22 个常规程序的写回例程进入次数从 8,308 降到 5,327，减少 35.88%。以 SLRE 为例，`pointer` 用 70,467 周期，保留新版 ROM 但禁止有待写数据时跨边复用的消融版用 70,558 周期，完整 `tagged` 用 59,170 周期。也有反例，zlib 四个输入相对 `pointer` 均变慢，几何平均增加 0.51%。一次写回例程可能执行多次访存。七个与软件插桩匹配路径和进入次数的程序中，硬件有五个更快。包 10 中可查 `results/ablation.json`、`results/natural.csv` 和 `results/matched-software.csv`。[机制、回退与软件基线][标签包]

## 同核跟踪在什么条件下占优

包 11 给原生 Rocket、`tagged` 和边界跟踪器换上同一套驱动，每个输入的三个模型运行字节相同的 ELF。计时取目标程序在被测调用前后读取的周期数。SSA 在计时结束后写出文件，跟踪器也可能在返回之后继续发出尾部字节。采集开销若要报到拿到完整结果为止，还须计入导出和排空时间。以下 **27.06%** 用于同核跟踪比较，上一节的 **26.63%** 用于旧驱动内的设计版本比较。[22 个原生分母与逐程序数据][主表]

- **接收端每周期可收 1 B。** 使用基础编码 `bt8`、8 项 FIFO 和无损反压，22/22 个程序的目标周期与原生完全相同。`tagged` 的几何平均开销为 27.06%。跟踪流合计 245,206 B，SSA 文件合计 14,544 B。逐程序看，SSA 仅在 9 项生成更小文件，其余 13 项跟踪更小。WikiSort 一项就贡献了全部跟踪字节的 72.87%。[逐程序字节数和周期][主表]
- **接收端每 64 周期可收 1 B。** 在三个指定输入上，地址复用版 `bt8r` 的无损运行分别用 533,027、228,449、2,801,678 周期。与相同输入的 SSA 窗口相比，CRC32、SLRE、picojpeg 分别为 **16.76×、3.84×、2.65×**。这个结果量化了接收速率对应用回压的影响。部署中的可用带宽需要实测。[包 11 的 `results/address-reuse.csv`][跟踪包]
- **覆盖范围。** 48 组基础编码扫描改变 FIFO 深度、接收周期或是否允许丢包。24 组无损配置均无丢包，24 组允许丢包的配置中有 14 组实际丢包。137 次主运行包含重复负载和不同配置。69 条完整流共 4,692 个逐路径字段与独立参考吻合。[带宽扫描表][扫描] · [覆盖统计][总核验]

## 134 KiB 长窗口保住了什么

包 12 在一次根函数进入和退出之间连续执行多次循环。每个负载使用同一个 ELF、相同 DRAM 参数、种子 1，三种模型均从复位开始。6 次 bt8r 校准、3 次 SSA 单循环复核后，完成 3 个负载 × 3 个模型的 9 次正式仿真。这里的 `bt8r` 开启地址复用、8 项 FIFO、无损反压，每周期可收 1 B。[窗口校准与正式报告][长窗]

| 负载 | 循环数 | 原生 / bt8r 周期（两者相同） | tagged 周期 | tagged 相对原生 | SSA 快照 B | bt8r 完整流 B | 前缀中计数有差异的路径 / 全部路径 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| CRC32 | 27 | 748,837 | 760,296 | +1.53% | 312 | 138,597 | 3 / 4 |
| SLRE | 58 | 1,551,493 | 3,032,098 | +95.43% | 1,016 | 137,476 | 9 / 15 |
| picojpeg | 6 | 4,352,582 | 6,257,568 | +43.77% | 1,336 | 149,311 | 10 / 20 |

三个程序等权的 `tagged` 周期开销为 **41.82%**。由单循环延长到表中窗口，三者各自的路径集合保持稳定，SSA 文件大小也保持不变。bt8r 的完整流则分别增至单循环的 26.43、56.62 和 5.98 倍。路径种类增多时，SSA 文件也会随有效记录数增长。[同一 ELF 的短长窗口复核][短长]

接收与留存采用不同口径。上表周期及完整字节流均来自 RTL 仿真，三个负载的 FIFO 丢包数均为零。随后对每条实测流**离线保留最早的 137,216 B**，解码所有完整包，舍弃截断的末包。三个前缀均缺少窗口结束包，完整包覆盖的窗口周期依次为 99.00%、99.80%、90.75%。前缀仍见到全部 39 条路径，但其中 22 条至少一项累计值偏离完整流，共 68/234 个字段不同。在每个负载内，SSA、完整流和前缀给出的独占周期第一热点一致。134 KiB 片上接收存储器的面积、写满后的硬件反压和搬运开销仍待单独实现与测量。[留存方法和结果][前缀] · [逐路径差异及热点地址][前缀明细]

## 路径信息能否改变软件优化决策

**littlefs 提供了一个具体例子。** 对一次 48 B 读取，按函数累计的首要热点是 `memcpy`，按单条路径的首要热点落在 `lfs_bd_crc → lfs_crc`。前者引出了对齐复制优化，后者引出了把块 CRC 临时缓冲从 8 B 调至 32 B 的改动。冻结方案后，在留出的 137 B 输入上关掉监测，用原生核比较。读取从 20,166 周期降到 15,466（只改复制）、19,673（只改 CRC）和 15,157（两项都改）。在读取、追加、重命名和枚举四项操作上，把路径指导改动叠加到复制优化之上又节省了 0.62%–3.66%。该后端采用内存模拟块设备。[包 06 的 `results/fs-case.csv` 和实验约定][历史包]

**CoreMark 给出了同等重要的持平结果。** 只允许将一个函数从 GCC O2 改为 O3。函数级、完整边界跟踪和 SSA 三种方法在训练输入上都选中 `core_bench_list`，因此三个留出输入分别执行同一份优化二进制。相对未修改程序的原生周期收益为 0.66%、1.00%、0.76%，三种方法在每个输入上的收益相同。这里报告的是一次软件改动的效果。结合长窗口结果，目前可以主张“恢复完整的逐路径累计值”，把“更常选对优化”作为待验证的问题。[留出输入逐项周期与 ELF 身份][留出]

## 论文定位与剩下的实验

调用上下文树及按上下文归属硬件事件已有先例。FirePerf 在 FPGA 加速仿真平台上从带外重建调用栈。RISC-V E-Trace 提供标准化的高效跟踪接口与编码。本项目的 `bt8/bt8r` 是在同一 Rocket 上实现、随调用边界发送六项计数增量的对照器。本文可由实验支撑的贡献，是退休边界归属、带标签的暂存与写回，以及它们在同一核上对面积、应用周期、导出带宽和留存完整性的实测取舍。[Ammons、Ball 与 Larus 的工作][上下文树] · [FirePerf 原文][FirePerf] · [RISC-V E-Trace 规范][ETrace] · [本项目对照器实现][跟踪RTL]

如果论文还要主张“有限预算提高最终优化收益”，最值得补的是一个**输入阶段会自然切换的独立应用**。先冻结训练输入、留出输入和只允许一处软件修改的预算，再让函数级统计、可分段采集的 bt8r 和 SSA 在相同容量、带宽下选点。用完整参考核验路径计数与选点，在留出输入上关闭监测，比较最终原生周期，同时报告采集期间的成本。这是后续实验建议。当前公开结果来自单核、单退休、裸机 RV64 Rocket 和一个物理工艺角，多核、任务切换及其他工艺角需要各自的验证。[现有决策对照][留出] · [现有留存对照][前缀]

## 怎样复核或交给第三人

全部原始数据按组提供。包 01、02 对应最小 dump 和计数边界修正，03–06 对应早期 ROM、软件基线和 precise，07–10 对应面积及写回演进，11 是同核跟踪与 CoreMark，12 是长窗口和留存分析。下面的 Linux 命令只下载最后一轮所需的文件。也可以在发布页手动下载两个同名实验包和校验清单，再从校验步骤开始。最后的比较会逐字节核对留存复算结果。[包清单与入口][目录] · [冻结的 SHA-256][清单]

```bash
gh release download experiments-2026-12-03 --repo chfff123/SSA-HPM \
  --dir ssa-hpm-check --pattern '12-long-window-134kib.tar.gz' \
  --pattern '12-retention-analysis.tar.gz' --pattern 'SHA256SUMS'
cd ssa-hpm-check
sha256sum --check --ignore-missing SHA256SUMS
tar -xzf 12-long-window-134kib.tar.gz
tar -xzf 12-retention-analysis.tar.gz
cd 12-long-window-134kib
sha256sum --check --quiet SHA256SUMS
python3 -B methods/verify.py crc32 slre picojpeg
python3 -B methods/verify_scaling.py
out=$(mktemp)
python3 -B methods/retention_impact.py > "$out"
cmp results/retention-impact.json "$out"
```

从新解压目录另外实跑过一次单循环 CRC32。bt8r 得到 29,930 个目标周期和 5,243 B 追踪流，字节与校准原件一致。机器环境、各程序输入与运行回执均随主包提供。[复跑回执][检查结果] · [逐包清单][包索引]

[目录]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/README.md
[发布]: https://github.com/chfff123/SSA-HPM/releases/tag/experiments-2026-12-03
[硬件]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/hardware/README.md
[Rocket]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/hardware/tagged/generators/rocket-chip/src/main/scala/rocket/RocketCore.scala
[CSR]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/hardware/tagged/generators/rocket-chip/src/main/scala/rocket/CSR.scala
[ROM]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/hardware/tagged/generators/chipyard/src/main/scala/SCCodeTable.scala
[格式]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/sources/pair-window.c
[样例]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/results/contexts-crc32.csv
[边界]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/02-counter-boundaries/boundary-before-after.csv
[核对程序]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/methods/verify.py
[原始重建]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/methods/ssa_reference.py
[逐窗]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/10-tagged-writeback/precise-windows.json
[指针对照]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/10-tagged-writeback/target-cycles.csv
[面积旧]: https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/07-precise-area.tar.gz
[指针面积]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/09-context-banks/routed.json
[标签面积]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/10-tagged-writeback/tagged-core.json
[增强跟踪面积]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/11-boundary-trace/bt8r-physical.json
[主表]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/11-boundary-trace/natural.csv
[扫描]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/11-boundary-trace/bandwidth.csv
[总核验]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/11-boundary-trace/summary.json
[跟踪RTL]: https://github.com/chfff123/SSA-HPM/tree/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/hardware/boundary-trace/rtl/
[跟踪包]: https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/11-boundary-trace.tar.gz
[标签包]: https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/10-tagged-writeback.tar.gz
[历史包]: https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/06-context-and-precise.tar.gz
[长窗]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/REPORT.md
[短长]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/results/short-to-long.json
[前缀]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/RETENTION.md
[前缀明细]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/long-window/results/retention-impact.json
[留出]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/results/11-boundary-trace/held-out.csv
[清单]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/SHA256SUMS
[包索引]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/artifacts.json
[检查结果]: https://github.com/chfff123/SSA-HPM/blob/6c8cbd6a6aceeb1412197a6036b5cd4c2c34b118/experiments/2026-12-03/verification/12-long-window-134kib.json
[上下文树]: https://pages.cs.wisc.edu/~larus/pp.html
[FirePerf]: https://alonamid.github.io/papers/asplos2020-fireperf.pdf
[ETrace]: https://docs.riscv.org/reference/e-trace/v2.0/index.html
