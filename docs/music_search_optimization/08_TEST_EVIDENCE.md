# 08　测试证据与失败清单

所有数据来自隔离模拟目录。未连接生产机、未执行外部补库、未调用播放下载接口。真实生产可用性仍待验证。

## 从哪里复核

| 证据 | 包含的观察 |
| --- | --- |
| [独立 4 首与更新验证](evidence/verify.tsv) | 68 行输入、期望、实际、判定。前 27 行为四首原始题目。`Verify` 用处理器实际对象复核原名、ID、歌手、歌词命中标志和封面 URL |
| [完整判定表](evidence/cases.md) · [逐次耗时](evidence/cases.csv) | 18 个规模与方案组合、每组 132 项质量输入和两轮混合查询，5,448 行。包括 E 的空、短、4,096 字符、混合脚本、组合重音、Emoji、日文、标点、同名同歌手异专辑和异歌手、15 个负例 |
| [热轮重测](evidence/extended/longer-cases.csv) · [随机位置单编辑](evidence/extended/spread-cases.csv) | 2,312 条与 4,096 条，含错误类型、种子、原名、期望 ID、实际前十、是否真的改变及耗时 |
| [完整次序](evidence/ranks.tsv) | 另跑一轮全部质量样本，保留最多 50 个返回 ID、首个相关排名和倒数，便于核对 MRR 与窗口外情况 |
| [Servlet](evidence/servlet.csv) | 8 个进程共 208 个独立断言记录。匿名模拟请求输入流经真实 doPost 到响应写出，每条记录有 HTTP 状态、响应长度、预期与实际 ID、校验和耗时 |
| [更新](evidence/updates.csv) | 126 次单曲提交，独立连接复核。包含首次成本 |
| [浏览器](evidence/ui/README.md) · [回归前](evidence/ui/before-ime-final.json) · [最终输入法](evidence/ui/header-ime-final.json) | 输入序列、事件时序、实际界面和请求计数。模拟网络环境，不涉及线上账号 |
| [JUnit 汇总](evidence/junit-summary.txt) · [失败方法](evidence/junit-failures.tsv) · [开发时异常](evidence/observations.txt) | 完整基线与改造后计数，逐个失败方法及故障证据。失败表中 1 表示该方法失败 |

## 用例与结果

- **四首独立库 PASS 27/27，目标均为第一名。** ID 1、2、3、4 对应小苹果、Rage Your Dream、5:20、Sunflower。此时 `520` 仅能作为 ID 3 的别名。另测 `ry` 找回 2。
- **加入干扰后的 F 部分失败。** L0 共 130/132，通过指定 25/27。`苹果` 和 `Your Dream` 均未在前十找到指定目标。前者有 4 个精确同名，精确直接返回。后者无精确同名，前缀竞争者挤占了内部片段的位置。L1、L2 各 129/132，指定各 24/27，另漏 `Rage Your`。L2 的 `苹果`、`Rage Your`、`Your Dream` 分别有 1,582、260、478 首**完整同名**，全部优先于 ID 1、2 的局部命中。可在模拟库执行 `SELECT raw,count(*) FROM title_lookup WHERE raw IN ('苹果','Rage Your','Your Dream') GROUP BY raw` 复核。未放宽判分。
- **L2 核心回归。** `Rage Your Dream` 返回 2，`RYD` 的 2 排第 9。`5:20` 与 `5：20` 都返回 3、15、19、16，未混入 17 的 `15:20` 和 18 的 `5:200`。`520` 返回 5、520、3。`qingtian`、`qt`、`zjl`、有空格和无空格的歌名歌手组合、歌词及编号均满足前十或首位规则。E 组 33/33。ID 4 同名数 1,578，指定 ID 的成功受升序破同分影响。
- **扩展容错 501/507 PASS。** 六条 FAIL 的错误输入为 `Rage Star ec5af`、`苹果 uSn 81ibi9`、`Your 海岸 biag5`、`Sunflower 길 71tqu0`、`Dream Sunflower d2uzq33`、`Sunshine Rage 1xb0qpd`，实际都为空。它们来自有界召回与评分链路，未逐条隔离具体哪个探针漏掉。交换相同字符的 5 条不计入分母。
- **写入与回滚。** 受控库暂停后台写线程，已通知且索引还没记录的新 ID 9001 经主库补读即可命中。改名后旧索引仍可见，处理器拒绝返回不一致原名，刷新后新名可搜。删除前后同理。四读一写交错八轮。用 SQLite 触发器强制标题写失败，分别验证单曲和周期刷新回滚，随后重试成功。切至旧路径返回的 `520` 仅为编号 520，切回 F 恢复三级结果。未演练生产二进制回滚。
- **补查与客户端。** 增加英文歌手缩写 `bw`、歌词换位 `LAYER STAKC FUNK`、全角原文及歌词标志断言。顶栏功能 41/41、输入法等 8/8、Node 14/14、Vite 生产构建通过。Web 验证使用合成事件，真实系统候选窗尚未人工验收。P95 529.1 ms 超出目标，详见 [06](06_BENCHMARK_REPORT.md)。

## 调试中发现的失败

1. 初始倒排在 `detail=none` 上限制列 MATCH，SQLite 不支持此模式的列过滤。改用表级 `title_postings MATCH ?` 并重新构建对照，失败轮不作为计时样本。详见 [SQLite FTS5 detail](https://www.sqlite.org/fts5.html#the_detail_option)。
2. 第一版 `2` 返回了编号 2 及 49 条片段，已改成没有同名标题就仅返回编号。输入法按下回车时仍在合成、抬起时已结束，原先错误发出三路正式查询，修正后再次验证。
3. 百万库无结果词 `火焰阿尔卑斯` 的一种拆分补查触发 SQLite 截止中断。按空结果判定通过，但不能把这次查询解释成已穷尽所有可能。原始时间和警告均保留。其余未达标项见 [06](06_BENCHMARK_REPORT.md)。

## 自动化验证范围

OpenJDK 27.0.1.1、JUnit Platform Console Standalone 6.1.3。后端专项含搜索包、MusicSearchRanker、MusicSearchHandler、UserSearchHistoryService、SystemSettingRegistry，**89/89 通过**。其中 OSA 对比全矩阵 58,564 次，并验证了码点边界、规范化扩展、短片段覆盖删除和事务异常。

| 代码 | 发现 | 通过 | 中止 | 失败 |
| --- | ---: | ---: | ---: | ---: |
| A 基线 | 659 | 610 | 10 | 39 |
| F 本地改动 | 670 | 629 | 2 | 39 |

失败的 39 个方法完全相同，分别在 AudioFingerprintEngineTest 9、RustFingerprintIndexTest 7、MusicRecognitionPersistenceTest 11 和 MusicRecognitionIndexRefreshTest 12。记录了 RustFingerprintIndex 初始化失败及识曲索引就绪超时。项目脚本打包 Linux x86_64 的 .so，本机是 macOS arm64，未加载原生识曲库。中止项不算通过。两轮使用独立目录，可用资源和测试前置条件不同，没有把中止数量之差当成改进。未修改这些模块。
