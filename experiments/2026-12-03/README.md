# SSA-HPM 实验归档

这份归档覆盖 2026 年 11 月 24 日至 12 月 3 日在单核 RV64 Rocket 上完成的 12 组实验。每组都可以单独下载。打开最近一轮的[长窗口测量报告](long-window/REPORT.md)可以查看目标周期、导出字节数和原始校验方法；[留存复算](long-window/RETENTION.md)列出 134 KiB 前缀对各条路径计数的影响。

共同作者交接稿列出了主实现、每组数字的比较基线和留出输入上的软件优化结果。[阅读共同作者交接稿](COAUTHOR-HANDOFF.zh-CN.md)

## 找到一组实验

| 包 | 实验 | 包中内容 | 解压后的阅读入口 |
| --- | --- | --- | --- |
| [01](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/01-counter-min.tar.gz) | 最小计数器测试 | `counter_min_test` 的模拟器、ELF、原始 dump、解析器和退休轨迹 | `README.md` |
| [02](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/02-counter-boundaries.tar.gz) | 计数边界修正 | 修正前后的逐函数计数、事件参考、基准和综合数据 | `报告.md` |
| [03](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/03-rom-and-baselines.tar.gz) | ROM 与早期应用对照 | ROM 修改、应用补丁、原生计时、微基准和 RTL 对照 | `报告.md` |
| [04](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/04-frozen-artifact.tar.gz) | 冻结复现包与软件对照 | 冻结源码、可复跑的 artifact、原始证据、配对工作负载和独立核验 | `artifact/README.md` |
| [05](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/05-edge-cache.tar.gz) | 调用边缓存 | 工作集局部性、编码、定向压力测试、采样和综合 | `MICRO实验记录.md` |
| [06](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/06-context-and-precise.tar.gz) | 上下文组织与 precise 版 | 精确版源码补丁、面积分解、深度与容量、应用、控制组、布局布线和复现工具 | `复现与测量口径.md` |
| [07](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/07-precise-area.tar.gz) | 保持计数语义的面积优化 | 相同程序的 precise 周期对照、时钟门控与布线后的单元面积 | `执行核面积优化对照.md` |
| [08](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/08-rom-writeback.tar.gz) | ROM 写回优化 | banked、inline 等版本的时间、写回证据与 fastlink 实验 | `写回优化实验.md` |
| [09](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/09-context-banks.tar.gz) | 上下文 bank 与活动项寻址 | Chisel 补丁、地址证明、周期配对、轨迹回放与物理结果 | `进一步优化实验.md` |
| [10](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/10-tagged-writeback.tar.gz) | 按上下文标签写回 | 完整 Chisel 源码、对 precise 及地址索引版本的配对、消融、计数核验和执行核物理结果 | `按上下文写回实验.md` |
| [11](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/11-boundary-trace.tar.gz) | 边界追踪与留出应用 | bt8、bt32、bt8r，带宽与 FIFO 扫描、独立应用、原始结果及布局布线证据 | `轻量跟踪与独立应用补实验.md` |
| [12](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/12-long-window-134kib.tar.gz) | 134 KiB 长窗口 | 三个 Embench 负载的 stock、tagged SSA、bt8r 配对，含校准、原始流、ELF、三个模拟器、运行库和解析结果 | `134KiB长窗口对照.md` |

## 下载和校验

GitHub Release 提供 gzip 压缩的 tar 包。[全部附件](https://github.com/chfff123/SSA-HPM/releases/tag/experiments-2026-12-03) · [每个文件包的 SHA-256](SHA256SUMS) · [机器可读的包清单](artifacts.json) · [包内普通文件的路径、字节数和 SHA-256](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/file-inventory.json.gz)

只验证最小 dump 和最新长窗口时，以下命令会取回相应的三个包和清单。用 GitHub 网页手动下载相同文件也可以。在 Linux 的工作目录运行：

```bash
gh release download experiments-2026-12-03 --repo chfff123/SSA-HPM \
  --dir ssa-hpm-evidence --pattern '01-counter-min.tar.gz' \
  --pattern '12-long-window-134kib.tar.gz' --pattern '12-retention-analysis.tar.gz' \
  --pattern 'SHA256SUMS'
cd ssa-hpm-evidence
sha256sum --check --ignore-missing SHA256SUMS
tar -xzf 01-counter-min.tar.gz
tar -xzf 12-long-window-134kib.tar.gz
tar -xzf 12-retention-analysis.tar.gz
```

下载整个 Release 可省去所有 `--pattern` 参数。完整下载后用 `sha256sum --check SHA256SUMS` 核对全部文件。包 08 的 `08-fastlink-audit.tar.gz` 和包 09 的 `09-context-banks-final.tar.gz` 含历史原始目录结构，各解压到独立的空目录。包 12 的留存分析补充包与长窗口主包解压到同一父目录。两个 `optional-*-build-cache.tgz` 是包 06 的历史构建缓存，仅在需要复用相应构建产物时下载。

## 复核最小测试

从已保存的二进制 dump 重新生成 CSV 和 JSON，并逐字节比较。需要 Python 3。

```bash
(
  cd 01-counter-min
  sha256sum --check --quiet SHA256SUMS
  out=$(mktemp -d)
  python3 -B chipyard/tests/parse_ssa_hpm_dump.py results/counter_min_context.bin \
    --csv "$out/counter.csv" --json "$out/counter.json"
  cmp results/counter_min_test.csv "$out/counter.csv"
  cmp results/counter_min_test.json "$out/counter.json"
)
```

包内的 `README.md` 另有从测试 ELF 重新启动历史 RTL 模拟器的步骤和 Chipyard 运行库依赖。该版最小测试解析得到两个上下文，原始结果和之后修正计数边界的结果分别保存在包 01 和 02。[解压后核验记录](verification/01-counter-min.json)

## 复核长窗口并启动模拟器

先对原始流、六项路径计数和短长窗口重新核验。以下命令用到长窗口包内的模型、ELF 和运行库。启动预编译的模拟器需要 x86-64 Linux 及兼容的 glibc 动态加载器。历史运行脚本要求工作目录与 Linux 根目录在同一个文件系统。

```bash
(
  cd 12-long-window-134kib
  sha256sum --check --quiet SHA256SUMS
  python3 -B methods/verify.py crc32 slre picojpeg
  python3 -B methods/verify_scaling.py
  out=$(mktemp)
  python3 -B methods/retention_impact.py > "$out"
  cmp results/retention-impact.json "$out"
  python3 -B methods/run_case.py crc32 bt8r 1 replay
)
```

发布前在全新解压目录执行了以上复核。两种监测模型分别核验了 234 个计数字段。另起模拟器运行的单循环 CRC32 为 29,930 个目标周期，5,243 字节的追踪流与原件逐字节相同。[核验记录](verification/12-long-window-134kib.json)

| 正式长窗口 | 循环数 | 原生 Rocket 周期 | tagged SSA-HPM 周期 | bt8r 周期 | SSA 导出 B | bt8r 完整流 B |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| CRC32 | 27 | 748,837 | 760,296 | 748,837 | 312 | 138,597 |
| SLRE | 58 | 1,551,493 | 3,032,098 | 1,551,493 | 1,016 | 137,476 |
| picojpeg | 6 | 4,352,582 | 6,257,568 | 4,352,582 | 1,336 | 149,311 |

每个负载的三个模型使用同一份 ELF。bt8r 配置为 8 项 FIFO、无损反压、接收端每周期可接收 1 字节、种子 1。134 KiB 是 SSA 的逻辑布局大小，也是对实测追踪流离线施加的留存容量。表中的周期来自目标程序。覆盖全部 39 条路径的前缀中，22 条路径至少一项累计值有变化，三个负载的第一热点均保持相同。逐路径数据列出了具体字段和热点地址。[测量报告](long-window/REPORT.md) · [留存复算](long-window/RETENTION.md)

## 实现与来源

- precise 的 Chipyard 和 Rocket Chip 补丁使用各自的上游基线，提交号、补丁摘要和源文件摘要随快照提供。[precise 源码身份](hardware/precise/verified.json)
- 包 10 的 tagged 版提供组成该设计的六个 Chisel 源文件。可逐个比对发布源码与编译时输入的 SHA-256。增量补丁的直接基线是地址索引版本。[tagged 源码](hardware/tagged/) · [源文件身份](hardware/tagged/source.json)
- 边界追踪对照含基础编码和复用最近目标地址的版本。包 11 包含硬件集成方法、输入和物理测量结果。长窗口使用了复用地址的 bt8r 实现。[基础 RTL](hardware/boundary-trace/rtl/BoundaryTrace.sv) · [bt8r RTL](hardware/boundary-trace/rtl/address-reuse/BoundaryTrace.sv)
- 逐阶段的主要 CSV 与 JSON 可直接浏览。完整报告、原始运行文件和历史构建记录按表中包号获取。[阶段结果](results/) · [长窗口测量脚本](long-window/methods/) · [上游许可文件](hardware/upstream-notices/)
