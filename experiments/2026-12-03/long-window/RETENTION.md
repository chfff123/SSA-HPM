# 134 KiB 留存对路径计数与热点选择的影响

取同一条 bt8r 硬件输出流，分别解码完整流和前 137,216 字节。按调用路径累计每个完整包的六项计数，舍弃截断的末包。以完整流为同一执行的参照，再比较前缀、完整流与 tagged SSA-HPM 各自的独占周期第一热点。

| 负载 | 前缀可见路径 / 完整流路径 | 累计值不同的路径 | 有差异的字段 / 全部字段 | 三种结果的第一热点 |
| --- | ---: | ---: | ---: | --- |
| CRC32 | 4 / 4 | 3 | 11 / 24 | 一致 |
| SLRE | 15 / 15 | 9 | 27 / 90 | 一致 |
| picojpeg | 20 / 20 | 10 | 30 / 120 | 一致 |

此次前缀覆盖全部 39 条路径。22 条路径至少一项累计值与完整流有差异，总计 68 / 234 个字段。三个负载的第一热点都相同，当前数据支持区分全窗口计数的完整性，关于优化选择的效果限于这三个观测。六项字段遵循实测协议，cycle 和 time 共用退休边界间的时钟差。调用地址、差异字段及各方法排名第一的路径保存在[逐路径结果](results/retention-impact.json)。

将同一 Release 的 `12-long-window-134kib.tar.gz` 和 `12-retention-analysis.tar.gz` 解压到同一父目录。运行以下命令可从原始字节流和冻结的 SSA 快照重算结果。

```bash
cd 12-long-window-134kib
python3 -B methods/retention_impact.py > /tmp/ssa-hpm-retention-impact.json
cmp results/retention-impact.json /tmp/ssa-hpm-retention-impact.json
```
