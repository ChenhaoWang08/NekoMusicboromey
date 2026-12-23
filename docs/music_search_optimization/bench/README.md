# 复跑音乐检索对照实验

`run.sh` 在独立的临时目录里创建模拟库、编译三套类并跑 A–F 六个方案。结果和源码快照保留在这次运行的目录中，仓库已有证据不会被覆盖。整个过程不启动 Jetty，不连接生产数据库，不调用站内搜索或第三方补库服务。

## 依赖

- macOS 自带 Bash、`/usr/bin/time -l`、Git、tar，另需 JDK 27、Python 3.9 及以上版本和标准库 `sqlite3`。日志统计读取 macOS 的资源字段，Linux 上的 GNU time 输出不能直接代入。
- 本地 Git 对象库须含基线 `b69b37db53b9918242aeed0189d96b0c0b989829`。浅克隆若缺少该对象，须先取得对应历史。运行时保留当前工作树中的生产改动，包含尚未提交的 `TitleIndex.java`。
- 设置 `BENCH_CP` 可完全离线使用已有依赖。它是用冒号连接的**绝对 JAR 路径**，包括编译与运行需要的传递依赖。请勿加入后端 `target/classes`、应用 JAR 或旧的实验类。若未设置，脚本使用 Maven 和临时本地仓库，按当前 `backend/pom.xml` 解析依赖，可能需要联网。两条路径都用 `javac --release 27 -encoding UTF-8 -proc:none` 编译。
- 每次运行创建新目录。完整实验同时保留三个规模的模拟主库、A 与 F 各自的索引、B 与 C 的候选库、写入日志及构建缓存。可将 `TMPDIR` 指向空间充足的本机目录。临时目录可能含本机配置及绝对路径，分享时请只选复核过的统计结果。

## 运行

从仓库根目录执行。如果 JDK 27 已在 PATH 中且可以使用 Maven，直接运行以下命令。建议先用 L0 检查依赖。

```sh
bash docs/music_search_optimization/bench/run.sh L0
```

已有离线依赖清单时，将以下路径替换为本机路径。`classpath.txt` 是一行以冒号分隔的绝对路径，与 Maven 的 `dependency:build-classpath` 输出格式一致。

```sh
export JAVA_HOME="/path/to/jdk-27/Contents/Home"
export BENCH_CP="$(cat /path/to/classpath.txt)"
bash docs/music_search_optimization/bench/run.sh all
```

省略参数等同 `all`。`L0` 仅跑 3,000 行，`all` 依次跑 L0–L2。标准输出中的 `ROOT=…` 给出本次临时目录。`environment.txt` 记录操作系统、CPU、内存、Java、Python 和代码版本。`checkout_head` 仅标识当前提交，未提交改动以本轮 `current/backend/src/main` 和 `bench` 的实际副本为准。运行失败时保留现场及日志。修正问题后重新运行即可生成独立的一轮。

| 级别 | 模拟曲库 | 热轮重复数 | 每个热轮请求数 |
| --- | ---: | ---: | ---: |
| L0 | 3,000 | 10 | 160 |
| L1 | 100,000 | 5 | 80 |
| L2 | 1,000,000 | 1 | 16 |

固定 JVM 参数为 `-Xms256m -Xmx4g -XX:ActiveProcessorCount=6 --enable-native-access=ALL-UNNAMED`。每个构建、每个方案的查询各启一个 JVM，记录 `/usr/bin/time -l`。每个方案内部先测一次含初始化的 `Rage Your Dream`，然后依次执行 quality、warm1、warm4。热轮分别使用一个和四个线程。脚本没有清空操作系统文件缓存。每个规模按固定方案顺序执行，磁盘缓存、JIT、机器负载和小样本都会影响结果，尤其是 L2 热轮的 P99。

## 被测边界

| 方案 | 类与索引 | 测量内容 |
| --- | --- | --- |
| A | `git archive` 导出的基线生产源码编译到 `old`，使用 `aN/fulltext.sqlite` | 反射调用基线 `MusicSearchHandler.searchMusic` |
| B | `dev` 只增加当前 `TitleIndex.java`、`Trial.java` 和 `Candidate.java`，其余使用 `old`，索引为 `aN/b.sqlite` | 等值、别名和前缀候选，按 ID 回表复核 |
| C | 同 B，索引为 `aN/c.sqlite` | 加入字符片段倒排、有限编辑距离与候选评分 |
| D | 共用 C 的索引 | `Trial.difference` 在相同匹配层级内增加统计距离次序 |
| E | 共用 C 的索引 | 对照组合倒排探针与单探针召回 |
| F | 当前完整生产源码单独编译到 `integrated`，使用 `fN/fulltext.sqlite` | `Fixture.wire(true)` 通过配置 getter 打开歌名检索，反射调用集成后的单曲处理器 |

`N` 代表曲库行数。`Fixture.java` 用种子 20261224 生成模拟曲目及近似干扰项，用 SQLite 适配原处理器所需的 SQL、正则和流式参数。`fN/music.sqlite` 是指向 `aN/music.sqlite` 的相对符号链接，`Fixture N existing` 只构建 F 的新索引。B 和 C 分开建库，各更新 ID 4 共 21 次，最后一次恢复原名。D、E 复用 C 的存储。`Eval.java` 固定 132 项质量输入与 16 种热轮输入，保留集种子为 91731。各方案取相同目标 ID。B–E 测候选检索与回表，A 和 F 还包含处理器的其他搜索分支。结果不能直接代替生产 MySQL、插件、真实音频文件、鉴权、HTTP 或浏览器的端到端测量。

## 查看与复算

- `aN.log` 和 `fN.log` 分别记录基线和集成后的建库计时与文件尺寸。F 复用主库，其首段只计跳过建主库步骤的用时。`aN/B.build`、`aN/C.build` 保留候选建库、逐次更新及文件大小。
- `aN/{A,B,C,D,E,F}.log` 保留首次查询、各轮计时和逐次结果。F 运行目录为 `fN`，日志放在 `aN/F.log` 便于按规模对齐。
- `evidence/metrics.md` 解释统计口径，`metrics.csv`、`metrics-runs.csv` 和 `metrics-status.csv` 是可读取的统计表。`cases.md` 列出逐项判定，`cases.csv` 包含全部原始查询耗时和前十 ID。业务用例 FAIL 保留在结果中。程序异常、缺行或资源日志不完整需要复查。
- 仅在完成 L0–L2 且包含 `capacity.py` 时生成 `evidence/capacity.csv`。它使用 A、B、C 的构建记录，L3–L6 为估算。F 独立构建尺寸请读 `fN.log`。

重新统计时把 `ROOT` 设为脚本打印的目录，使用该目录内的脚本副本。请保留模拟主库，统计器会只读核对同名数量。

```sh
ROOT="/path/to/neko-search.XXXXXXXX"
python3 -B "$ROOT/bench/summarize.py" "$ROOT"
# 仅用于已跑完 L0–L2 的完整批次
python3 -B "$ROOT/bench/capacity.py" --logs "$ROOT" > "$ROOT/evidence/capacity.csv"
```

## 百万行补充实验

先跑 `run.sh all`，保留输出目录及 `JAVA_HOME`。若主实验通过 `BENCH_CP` 提供依赖，继续使用相同的值。若由 Maven 生成依赖清单，补充脚本自动读取 `ROOT/dependencies.txt`。

```sh
ROOT="/path/to/neko-search.XXXXXXXX"
bash docs/music_search_optimization/bench/extended.sh "$ROOT"
```

脚本复用 `a1000000`、`f1000000` 和候选 C 的既有索引，无需再建库。A 和 F 各执行一次 `Eval 32`，随后按两个种子 71293、86471 运行 `Spread.java`，比较 C、And、E、F。需等待全部十个进程结束。每次运行单独保留 `ROOT/extra.*` 暂存副本，日志校验成功后更新 `ROOT/longer/a1000000/{A,F}.log`、`ROOT/s{种子}-{方案}.log` 和 `ROOT/evidence/extended/`。主实验的短轮日志不变。输出包括整轮与各类 P50、P95、P99、吞吐、原始查询和换位未改变内容的独立统计。

复算已有日志无需运行 Java。从临时副本执行下列命令，将结果写在 `ROOT/evidence/extended/`。若在仓库执行 `python3 -B docs/music_search_optimization/bench/extended.py "$ROOT"`，则会更新仓库的 `evidence/extended/`。

```sh
python3 -B "$ROOT/bench/extended.py" "$ROOT"
```

单曲增量更新实验可复用 L0 或完整主实验目录。`refresh.sh` 只在临时副本更改模拟曲目，分别测量 A、F 的 `refreshOne` 入口至返回。每组 21 次，纳入首次打开与提交，主库改名和独立连接的提交检查不计时。输出包含原始纳秒、P50、P95 和最大值。

```sh
bash docs/music_search_optimization/bench/refresh.sh "$ROOT" > "$ROOT/evidence/updates.csv"
```

## 完整排序、响应和测试

主脚本另跑 Verify 的 4 首和 3,000 首独立库、ServletProbe 的八个进程，分别输出 `evidence/verify.tsv` 和 `evidence/servlet.csv`。检查 status 列了解业务断言，进程正常退出不表示每条质量判断都通过。storage.py 从构建与更新日志生成 storage.csv，并对模拟主库和 F 的只读连接执行代表性 EXPLAIN QUERY PLAN，生成 plans.csv。详见 [测试证据](../08_TEST_EVIDENCE.md)。

在仓库根目录执行以下补充检查。保持原有 JAVA_HOME 与 BENCH_CP，若由主脚本解析依赖则复用 ROOT 中的 dependencies.txt。JUNIT_JAR 为独立 Console Standalone 6.1.3 的绝对路径。JUnit 脚本有任何失败都会保留日志并以非零状态退出。原生音频测试需要对应平台的运行库。

```sh
bench=docs/music_search_optimization/bench
bash "$bench/ranks.sh" "$ROOT"
export JUNIT_JAR="/path/to/junit-platform-console-standalone-6.1.3.jar"
bash "$bench/junit.sh" "$ROOT"
```

ranks.sh 打印本轮 ranks.tsv 位置。按规模和实验臂对正例 rr 列求算术平均，即为最多 50 首结果的 MRR。按 size、arm、i 对齐 `cases.csv` 的 quality 行即可确认前十次序。全量基线使用挂载的原生产资源和测试目录，未改历史 Git 提交。UI 单独按[浏览器步骤](../evidence/ui/README.md)复验，全部网络响应在测试进程内模拟。

本轮 A–F、长热轮、分层编辑、更新和测试分步执行，原始临时目录中 F 类目录名为 final。统一脚本的独立 L0 重跑完成全部六组、四首与增量验证及八个 Servlet 进程。没有把临时目录、本机配置或 JAR 加入项目。完整主脚本的 L1、L2 由对应分步命令实际执行。完整地重新跑一次会产生新的计时，受 JIT、文件缓存和调度影响。
