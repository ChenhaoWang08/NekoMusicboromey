# 02　音乐名称检索技术研究

**基准日 2026-12-24（日本时间）**　代码基线 `b69b37d`。本章给出实验假设、技术限制和依赖核查。论文、官方示例里的速度不能代表本机或生产。实际性能、准确率、资源消耗和采用决定分别查阅 [06 对照实验](06_BENCHMARK_REPORT.md)、[08 测试证据](08_TEST_EVIDENCE.md) 和 [11 最终决策](11_FINAL_VERDICT.md)。没有单独跑过的库不作性能排名。

**建议先比较的路径**　同一首歌可能有多个可检索名称，同一个名称也可能对应多个作品。把原文、规范名和带来源的别名分别映射到真实 Music ID。完整歌名由有序键或哈希表定位，输入片段由前缀范围、短串和倒排定位，拼写错误只在候选中复核。保留现有歌手、专辑、拼音、首字母和歌词召回。相比新增服务，复用进程内 Java 与 SQLite 能少引入一套同步和部署流程，能否降低延迟仍须实验。

## A　字符规范化与多语言

1. **显示与检索分开。** 保留原始标题、歌手、专辑、原始标点和 ID。输入输出使用有效 UTF-8，数据库核对连接、列及排序规则，MySQL 需要四字节字符支持。Java `String.length()` 计 UTF-16 代码单元，切片和编辑距离以码点为宜。用户看到的一枚组合 Emoji 可能跨多个码点，UI 截断宜按扩展字素簇。测试 `é` 与 `e + U+0301`、扩展汉字、带连接符的 Emoji、空输入与超长输入。[RFC 3629，2003-11](https://www.rfc-editor.org/rfc/rfc3629)、[MySQL utf8mb4](https://dev.mysql.com/doc/refman/8.4/en/charset-unicode-utf8mb4.html)、[Unicode UAX #29，2026-09-01](https://www.unicode.org/reports/tr29/)。
2. **分层处理等价关系。** 第一层逐字符原文相等。NFC 处理规范等价，NFKC 还折叠全半角、兼容符号等，可能把 `①` 与 `1` 合并，只适合派生键。对整串做规范化，再统一空白、折叠大小写，按需要再次规范化。`５：２０`、`5：20` 变成 `5:20`，冒号保留。去重音、去空格、去标点只产生弱匹配键，例如 `Sun Flower` 对 `Sunflower`。切勿把该键作为唯一键。[UAX #15 修订 58，2026-08-12](https://www.unicode.org/reports/tr15/tr15-58.html)、[JDK Normalizer](https://docs.oracle.com/en/java/javase/27/docs/api/java.base/java/text/Normalizer.html)。
3. **Case Folding 有版本。** `toLowerCase(Locale.ROOT)` 避开主机区域设置，但没覆盖完整折叠，例如 `ß` 对 `ss`。Java 27 提供 `equalsFoldCase` 和 `compareToFoldCase` 用于比较，构建哈希键还需等价的字符串映射。若采用完整映射，锁定表版本和默认非土耳其语规则。Unicode 18 已发布，JDK 27 的 Character 版本表最新映射为 Java 26 引入的 Unicode 17。项目另有静态表，不能假定三者相同。[Unicode 18，2026-09-16](https://www.unicode.org/versions/Unicode18.0.0/)、[CaseFolding 18 数据](https://www.unicode.org/Public/18.0.0/ucd/CaseFolding.txt)、[Java Character](https://docs.oracle.com/en/java/javase/27/docs/api/java.base/java/lang/Character.html)、[Java String](https://docs.oracle.com/en/java/javase/27/docs/api/java.base/java/lang/String.html)。
4. **复用词典。** 基线 [Analyzer.normalize](../../backend/src/main/java/com/neko/music/search/Analyzer.java#L307) 逐码点查兼容表、去组合音标、折叠异体和小写、繁转简，不能把这一过程当成整串 NFKC。`小蘋果` 需繁简映射，`小苹菓` 还应测试形近字或编辑距离。全拼和拼音首字母从 [PinyinFacade](../../backend/src/main/java/com/neko/music/search/PinyinFacade.java#L30) 的词、字、表外回退产生，先做词级多音字消歧。英文词首字母 `RYD` 和中文拼音首字母分别验收。假名、谚文用单字及双字，日文读音来自 [JapaneseReadings](../../backend/src/main/java/com/neko/music/search/JapaneseReadings.java#L24)。词典或规范化规则变更时索引与查询必须同版，重建后再切换。
5. **预定义别名有边界。** 对译名、罗马音、口语数字保留记录 `(别名, 语言, 来源, ID)`，允许多值。`五冒号二十` 可显式指向 `5:20`。若曲库有 `520`，原文优先，再考虑弱别名。`5:2` 是前缀，`5:20AM` 是延展，`15:20`、`5:200` 是需要单测的数字边界。原 [时间正则](../../backend/src/main/java/com/neko/music/service/MusicSearchRanker.java#L97) 要求两位分钟且只接受 ASCII 数字。纯数字还涉及既有 ID 查找，必须单列“标题 520 与 ID 520 同时存在”的冲突，保持显式 ID 定位和播放契约，不把两首作品合成同一 ID。以上是设计与检查项，实际覆盖见 08。

## B　精确查找与同名映射

令 `m` 为查询码点数，`U` 为不同键数，`h` 为命中 ID 数，`B` 为页分支数。以下是复杂度模型，返回全部同名记录至少要处理 `h` 项。

| 结构 | 查找、更新与空间取舍 | 在本项目中的用途 |
| --- | --- | --- |
| [Java HashMap](https://docs.oracle.com/en/java/javase/27/docs/api/java.base/java/util/HashMap.html) | 新字符串计算哈希需读完整键，散列良好时期望总成本 `O(m+h)`。冲突仍比较完整键。对象、扩容与新旧快照共存会占堆 | 紧凑数据集的精确对照。值存 ID 列表，按 ID 增删，不能后写覆盖同名歌 |
| [数据库 Hash Index 与 B-tree](https://dev.mysql.com/doc/refman/8.4/en/index-btree-hash.html) | 哈希索引适于等值，不能完成前缀范围。B-tree 约 `O(log_B U)` 页定位，另计每次字符串比较和连续读取。前导通配符不提供固定左边界 | 核对引擎能力，不能假定 InnoDB 可直接建任意哈希索引。优先对照 SQLite `(规范键, ID)` 覆盖索引，写时事务更新。[SQLite 查询规划](https://www.sqlite.org/queryplanner.html) |
| [最小完美哈希 MPHF，2017-02](https://arxiv.org/abs/1702.03154) | 静态已知集合无碰撞。未知键也可能落到已有槽，仍需完整键校验。函数体大小不含键、多 ID 列表和更新层 | 可用于离线快照。频繁增删需增量层、删除标记与定期重建，首轮不引入 |
| [Compact Trie / MARISA](https://github.com/s-yata/marisa-trie)、[Lucene FST](https://lucene.apache.org/core/10_3_1/core/org/apache/lucene/util/fst/FST.html) | 按输入标签沿路径定位，共用前缀，最小化自动机还可复用等价后续状态。边查找及枚举输出另计。FST 可输出列表偏移 | 大型静态词典或补全可试。必须把词典序号映射回真实 ID。MARISA 为 C++ 静态实现，需额外绑定。已有 Java 和 SQLite 对照优先 |

**一致性约束**　删除一条同名记录只移除对应 ID。改名需原子处理旧键、别名和片段，跨库异步时记录版本或水位并支持补偿。回表剔除已删除、不可见及改名后不匹配的候选，按 ID 去重并保留最高层级。先截断后按新旧顺序取样会漏掉旧歌，必须用高频同名、冷门老歌和更新并发作对照。

## C　连续输入与补全

| 方式 | 做法及失效条件 |
| --- | --- |
| Prefix Search / FST Completion | 用与键排序一致的下界查找，按相同前缀顺序枚举，或沿 FST 读取建议。一个字母可能有巨大子树，需限制读量并验证排序。字典序前 K 个不一定是评分前 K 个。[Lucene FSTCompletion](https://lucene.apache.org/core/10_3_1/suggest/org/apache/lucene/search/suggest/fst/FSTCompletion.html)、[Elastic 补全建议](https://www.elastic.co/docs/reference/elasticsearch/rest-apis/search-suggesters) |
| Search-as-you-type / Edge N-gram | 词首按长度建立前缀，配合相邻词组合处理 `Rage Your`。每词额外产生一段前缀列表，最大长度太小会漏掉长输入。SQLite FTS5 的 `prefix` 只加速已分词的词首。[Elastic 输入即搜](https://www.elastic.co/docs/reference/elasticsearch/mapping-reference/search-as-you-type)、[Edge N-gram](https://www.elastic.co/docs/reference/text-analysis/analysis-edgengram-tokenizer)、[FTS5 前缀索引](https://www.sqlite.org/fts5.html#prefix_indexes) |
| Infix Search | `Your Dream` 属词中起始的短语，`flower` 位于单词内部，后者需要字符片段或等效索引。先取候选再核连续原串，避免只共享字符的误匹配。[字符 N-gram](https://www.elastic.co/docs/reference/text-analysis/analysis-ngram-tokenizer) |

**增量式输入**　按 `R → Ra → Rag → Rage → Rage Your → Rage Your Dream` 和反向退格录制输入事件、请求、实际渲染。追加字符时可复用同一代索引的前缀节点或范围，不能只过滤上次已截断的 K 项。退格、粘贴、输入法合成结束及路由切换均以最新完整查询为准。合并相同请求，限制在途数量，过期请求取消并校验请求序号。取消浏览器请求未必停止服务端计算，后端也要限制候选与时间。基线 [useSearchResults.js](../../frontend/src/composables/useSearchResults.js#L62) 已有监听清理，输入建议与正式搜索应各自验证。计时包含防抖、网络和渲染。[Vue Watchers](https://vuejs.org/guide/essentials/watchers.html)、[Fetch Standard](https://fetch.spec.whatwg.org/)。

## D　模糊召回、复核与剪枝

**按长度分流。** 先检索原文、规范名和可用别名。长度按规范化后的码点计，同时限制展开前后的长度。空串返回空结果。以下为实验建议，不能把近似剪枝描述成完整召回。

| 查询 | 先查什么 | 必查反例 |
| --- | --- | --- |
| 1 个码点 | 精确、前缀，若需要中间命中再取单字倒排。禁用任意一次编辑的宽泛匹配 | 高频 `R`、`小`、单个增补平面字符。单字表可能接近全库，需限制读取 |
| 2 个码点 | 精确、前缀、Bigram 自身倒排，校验连续性 | `苹果`、`Ra`。不能要求出现 Trigram，也不能只取两个单字并集 |
| 3 个及以上 | Trigram / Bigram 倒排召回，验证子串、词序，再按输入长度和编辑预算做复核 | `小苹菓` 与 `小苹果` 没有公共三元组，`Rgae` 与 `Rage` 也没有公共三元组。必须保留更短片段或其他候选来源 |

[SQLite FTS5 Trigram](https://www.sqlite.org/fts5.html#the_trigram_tokenizer) 对少于三个 Unicode 字符的全文查询没有命中。缺乏可索引的固定片段时，某些 `LIKE` 或 `GLOB` 路径还会退化为扫描。FTS5 于 [2015-10-14](https://www.sqlite.org/releaselog/3_9_0.html) 随 SQLite 3.9.0 发布，Trigram 于 [2020-12-01](https://www.sqlite.org/releaselog/3_34_0.html) 加入。基线的 [分词器](../../backend/src/main/java/com/neko/music/search/Analyzer.java#L24) 与 FTS5 原生 Trigram 是两种方案。不能仅凭驱动版本推断已建相应索引。

**C 与 E 的差异。** 长度为 `n` 的键有 `max(0,n−g+1)` 个长度 `g` 的连续片段位置。C 取若干片段的倒排并集。E 先尝试连续子串，再取分散位置的片段组合及连续锚点，目标是降低共同前缀、常见后缀带来的候选膨胀。记录各路读取的倒排项数、去重后候选、触顶率及漏召回。普通 Levenshtein 下，把足够长的串切成 `d+1` 个不重叠片段，至多 `d` 次插删改至少留下一个完整片段。跨界换位能同时破坏两片，限额、抽样或只取部分片段也会打破该条件。E 借鉴分段思想，不继承原算法的完备性保证。[Pass-Join，PVLDB 5，2011-11，2012 会议](https://www.vldb.org/pvldb/vol5/p253_guoliangli_vldb2012.pdf)。

| 方法 | 本项目应如何比较 |
| --- | --- |
| Damerau-Levenshtein 与 OSA | 相邻换位可把 `Rgae` 改成 `Rage`。OSA 限制对子串的重复编辑，和完整 DL 有差别，例如 `CA → ABC` 完整 DL 为 2、OSA 为 3。先用长度差剪枝，在阈值带内动态规划，保留换位所需的前两行。长度差过滤只用于整串纠错，不能过滤较长标题的合法前缀。[Damerau，1964-03](https://doi.org/10.1145/363958.363994)、[Lowrance 与 Wagner，1975-04](https://doi.org/10.1145/321879.321880)、[Lucene FuzzyQuery 的 OSA 与两次编辑上限](https://lucene.apache.org/core/10_6_1/core/org/apache/lucene/search/FuzzyQuery.html) |
| Levenshtein Automaton / Bit-parallel | 自动机与有序词典联合遍历，适用于低编辑上限。Myers 用机器字并行推进动态规划，经典实现不直接覆盖 OSA 换位。长模式需多字处理。只有候选复核经剖析确为主要开销才值得更换。[Lucene LevenshteinAutomata](https://lucene.apache.org/core/10_3_1/core/org/apache/lucene/util/automaton/LevenshteinAutomata.html)、[Myers，1999-05](https://doi.org/10.1145/316542.316550) |
| Jaccard | 按统一规则构造不同片段的集合，交集大小除以并集大小。空并集跳过这项。它不保留全局顺序与重复次数，配合连续性、词序及 OSA 复核。[Stanford IR 教材，2009 在线版](https://nlp.stanford.edu/IR-book/html/htmledition/k-gram-indexes-for-spelling-correction-1.html) |
| BM25 | 按词稀有度、饱和词频、长度校正评估长文本和歌词。短标题精确优先级独立。SQLite `bm25()` **越小越好**，既有 [FtsStore](../../backend/src/main/java/com/neko/music/search/FtsStore.java#L322) 已用于 FTS 内排序，不能把负分直接当正向匹配度相加。[Robertson 与 Zaragoza，2009](https://doi.org/10.1561/1500000019)、[FTS5 BM25](https://www.sqlite.org/fts5.html#the_bm25_function)、[OpenSearch 关键词检索](https://docs.opensearch.org/latest/search-plugins/keyword-search/) |
| Top-K | 将原文、规范名、别名、前缀、子串、模糊分级。同级再比较得分和稳定 ID。若有 `C` 个已去重候选，用最差结果在顶的固定堆，维护成本 `O(C log K)`，返回前单独排序。堆只减少排序，不减少召回量。[Java PriorityQueue](https://docs.oracle.com/en/java/javase/27/docs/api/java.base/java/util/PriorityQueue.html) |
| WAND / Block-Max WAND | WAND 通过词项贡献上界判断能否超过当前第 K 名，BMW 使用分块上界跳过更多区间。必须在相同排序层级内覆盖全部正向贡献，且处理并列。仅按词频或固定 LIMIT 跳过候选属有损截断。现有 JDBC 接口没有给 Java 返回分块评分上界，首轮不自行实现。[WAND，2003-11-03](https://doi.org/10.1145/956863.956944)、[BMW，2011-07-24](https://doi.org/10.1145/2009916.2010048)、[Elastic 实践，2019-02-05](https://www.elastic.co/blog/faster-retrieval-of-top-hits-in-elasticsearch-with-block-max-wand) |

## E　字符坐标与统计模型的可证伪假设

| 特征 | 信息与反例 | 可验证的用途 |
| --- | --- | --- |
| 位置 `X=i`、码点 `Y=cpᵢ`、`F(i)=cpᵢ` | 保存有序的全部点就是原串的另一种表示。拟合曲线可能丢失局部差异 | 顺序有用，连续前缀、位置倒排或短语验证可以直接利用。逐曲拟合没有天然的索引定位能力 |
| 相邻差 `Δᵢ=cpᵢ₊₁−cpᵢ` | 保留首码点后可重构。丢掉首码点时 `abc` 与 `xyz` 差分同为 `[1,1]` | 只能作统计对照，不适合作为等价判据 |
| Mean 与 Variance | `abc` 和 `cba` 均值都是 98，总体方差都是 2/3，排列顺序完全不同 | 可以分桶，但没有已证实的编辑距离安全界。不能因此排除候选 |
| MSE | 等长按位平方差取均值。`ab` 对 `bc` 均方误差为 1，`aB` 对 `ab` 原始码点均方误差为 512，后者大小写折叠可完全相同。插入一个字符还会导致后续整体错位 | 仅对同一规范化、相同长度且非空的字符串比较，或先声明对齐办法和代价。避免整数平方溢出 |
| 排列及连续特征 | `abc` 与 `cba` 的双字片段不同。二元组仍会碰撞，例如 `abaca` 与 `acaba` 的双字集合相同 | 可用片段倒排加速，连续长度、词序可能在同一层级提供额外判别力，最终回查字符串 |

这些例子是可手算的反例。统计量都是原串的确定性派生量，是否对**已有评分器**有新增排序价值只能靠消融。比较 D 与去掉统计特征的同候选、同预算、同排序层级版本，分开看候选覆盖率、MRR、NDCG、尾延迟、内存。若只改变排序，候选集合中不存在的目标无法被恢复。统计结果无稳定增益就不进入在线路径，未实现的变体保持未验证。详见 [05 数学模型](05_MATHEMATICAL_MODEL.md)。

## F　语义搜索的适用边界

- **Text Embedding 与 Vector Search。** `Sunflower` 是实体名称，先通过词法查找定位。`适合在沙漠日落时听的音乐` 可另设语义任务，需有音乐标签、描述或获授权的歌词作编码输入，并有人评相关性。短标题向量相近不能证明同一作品。用本地文本编码器和精确向量扫描作离线对照，只能返回已映射的真实 ID。[Sentence-BERT，EMNLP 2019](https://aclanthology.org/D19-1410/)。
- **ANN 与 HNSW。** HNSW 是图式近似近邻索引。比较建图参数、查询探索量、召回与内存，先对精确向量检索验证 ANN 召回，再对人工标注验证语义相关性。仅 `N` 条 `d` 维 float32 原向量即需 `4Nd` 字节，另外还要图边、ID、模型及更新代价。[HNSW 原论文，2016-03 首稿](https://arxiv.org/abs/1603.09320)、[OpenSearch ANN](https://docs.opensearch.org/latest/vector-search/vector-search-techniques/approximate-knn/)。
- **Hybrid Search 与 RRF。** 词法、语义分别输出名次，同 ID 融合 `Σ 1/(k+rank)`，缺席项贡献为零。避免直接相加不同尺度的分数，但窗口和 `k` 仍需验证。精确层级保持独立。[RRF，SIGIR 2009](https://research.google/pubs/reciprocal-rank-fusion-outperforms-condorcet-and-individual-rank-learning-methods/)、[OpenSearch 2.11 起的混合查询](https://docs.opensearch.org/latest/vector-search/ai-search/hybrid-search/index/)、[2.19 起的排名融合](https://docs.opensearch.org/latest/search-plugins/search-pipelines/score-ranker-processor/)。
- **Learning to Rank。** 有足量独立标注、曝光信息和防泄漏划分后，才对同层级候选尝试 LambdaMART 等重排，检验热门歌曲偏差与新歌冷启动。四首指定歌曲和模拟扰动不足以训练或证明泛化。[微软技术报告，2010-06](https://www.microsoft.com/en-us/research/publication/from-ranknet-to-lambdarank-to-lambdamart-an-overview/)。此次不要求模型、向量数据库、外部 AI API 或查询外发，也不从词法实验推导语义效果。

## G　检索链路依赖、版本及兼容性

基线来自 [后端 POM](../../backend/pom.xml)、[构建镜像](../../backend/Dockerfile)、[前端声明](../../frontend/package.json) 和现场安装包。下表按本轮查询可见的正式版本记录，排除 EA、alpha、beta、里程碑和 RC。官方注明发布日期时采用该日，其余 Maven 日期取 Central 相应版本目录中 POM 的时间，npm 日期取注册表 `time` 的 UTC 日。上传、官方发布和仓库最后推送含义不同。滚动手册无独立发布日期时只作行为依据，核查日见页首。**不把最新版视为本次实测版本。**

### 语言、构建与浏览器

| 组件 | 仓库或现场 → 核实的稳定版 | 维护、许可与兼容判断 |
| --- | --- | --- |
| Java / OpenJDK | 编译目标 27，镜像运行阶段固定 [Liberica 27.0.1.0.2+5，2026-10-23](https://github.com/bell-sw/Liberica/releases/tag/27.0.1.0.2%2B5) → [27.0.1.1+5，11-18](https://github.com/bell-sw/Liberica/releases/tag/27.0.1.1%2B5)。[Oracle JDK 27.0.1.1+4，11-17](https://www.oracle.com/java/technologies/javase/27all-relnotes.html) | Java SE 27 于 2026-09-15 发布，仍有维护更新。OpenJDK [GPLv2 与适用文件的 Classpath 例外](https://github.com/openjdk/jdk/blob/master/LICENSE)。厂商构建和再分发条款分开核对。现场默认 JDK 25 不能直接编译 release 27，实验需看 06 指定的工具链 |
| Maven | 镜像 3.10.0（2026-09-27）→ [3.10.3，12-07](https://maven.apache.org/docs/history.html) | [3.10 与 3.9 受维护](https://maven.apache.org/download.cgi)，[Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0)。4.0.0-rc-7 不算稳定 |
| JavaScript / Node.js | [ECMA-262 第 17 版，2026-06](https://ecma-international.org/publications-and-standards/standards/ecma-262/)。[Node 官方索引](https://nodejs.org/dist/index.json) 显示镜像 22 分支为 22.24.0（12-07），现场 26.0.0（05-05）→ 26.15.1（12-17，LTS） | 两个分支均有维护，镜像未锁补丁。[发布计划](https://nodejs.org/en/about/previous-releases)、[MIT 及随包第三方许可](https://github.com/nodejs/node/blob/main/LICENSE)。构建支持范围 `^20.19.0 或 >=22.12.0`。浏览器能力另测 |
| [npm](https://registry.npmjs.org/npm) | 镜像 [11.19.1，2026-08-26](https://registry.npmjs.org/npm/11.19.1)，现场 11.12.1 → [12.2.3，11-18](https://registry.npmjs.org/npm/12.2.3) | Artistic-2.0，近期有发布。12.2.3 要求 Node 22.22.2 以上同主版、24.15 以上同主版或 26+，镜像单独固定 npm 是为了规避既有安装问题 |
| Rust | 镜像 1.100，稳定 [1.100.1，2026-11-27](https://blog.rust-lang.org/2026/11/27/Rust-1.100.1/)，[正式发布清单](https://blog.rust-lang.org/releases/) | [MIT / Apache-2.0 与随附条款](https://github.com/rust-lang/rust/blob/main/COPYRIGHT)。仅经典声纹引擎，本轮文字查找在 Java。除非剖析证明解码、复制或堆占用是瓶颈，不为 SIMD、内存映射、零复制或压缩倒排新增跨语言调用 |

前端没有跟踪有效的 npm 依赖锁，根 [package-lock.json](../../package-lock.json) 不含前端依赖树。以下均为 MIT、2026 年 12 月仍有正式发布，实装从 `frontend/node_modules` 读取。链接指向原始 npm 元数据，查看 `dist-tags.latest`、`time`、`versions[版本].license`、`engines` 和 `peerDependencies`。日期均为 2026-12 的日号。

| 包 | 声明下界或固定值（发布日期） | 现场安装 | 稳定版（发布日期） | 用途 |
| --- | --- | --- | --- | --- |
| [Vue](https://registry.npmjs.org/vue) | 3.5.47（03） | 3.5.48 | 3.5.48（18） | 监听、失效清理 |
| [Vue Router](https://registry.npmjs.org/vue-router) | 5.7.5（17） | 5.7.6 | 5.7.6（18） | 路由换词。当前 Vue 3.5.48 满足其 3.5.34 以上同主版本约束 |
| [Vite](https://registry.npmjs.org/vite) | 8.4.4（15） | 8.4.5 | 8.4.5（21） | 构建。开发服务器时延与生产构建分开记录 |
| [plugin-vue](https://registry.npmjs.org/@vitejs%2Fplugin-vue) | 6.1.1（02） | 6.1.2 | 6.1.2（18） | 编译单文件组件，Node 范围同前 |
| [Axios](https://registry.npmjs.org/axios) | 固定 1.22.0（02） | 1.22.0 | 1.23.0（22） | 结果页实际走原生 fetch。升级 Axios 无法直接改变该调用的取消语义 |

### 存储、字词与服务端

| 组件 | 基线 → 可核实的稳定版与日期 | 维护信号、许可和适用性 |
| --- | --- | --- |
| MySQL Server | 仓库未锁线上版本。[26.10.0.1](https://dev.mysql.com/doc/relnotes/mysql/26.10/en/)、[9.7.4.1](https://dev.mysql.com/doc/relnotes/mysql/9.7/en/)、[8.4.13.1](https://dev.mysql.com/doc/relnotes/mysql/8.4/en/) 均于 2026-11-24 发布。27.1 是 EA | [社区版](https://dev.mysql.com/downloads/mysql/) GPLv2。独立服务，未随此次修改分发。三个分支有近期更新。真实版本、排序规则、执行计划未知，SQLite 实验不能代证 MySQL |
| Connector/J | [26.10.0，2026-10-21](https://dev.mysql.com/doc/relnotes/connector-j/en/)，同最新正式版 | [支持 MySQL 8.4+、JRE 8+](https://dev.mysql.com/doc/connector-j/en/connector-j-versions.html)。[GPLv2 + Universal FOSS Exception 1.0](https://repo.maven.apache.org/maven2/com/mysql/mysql-connector-j/26.10.0/mysql-connector-j-26.10.0.pom)，打包时单独核查[例外条件](https://oss.oracle.com/licenses/universal-foss-exception/)，勿假定任意 GPLv2 均兼容 |
| SQLite / Xerial JDBC | 核心 [3.54.1，2026-10-16](https://www.sqlite.org/releaselog/3_54_1.html) → [3.55.0，12-07](https://www.sqlite.org/releaselog/3_55_0.html)。驱动 [3.54.1.0，10-29](https://repo.maven.apache.org/maven2/org/xerial/sqlite-jdbc/3.54.1.0/) → [3.55.0.0，12-09](https://repo.maven.apache.org/maven2/org/xerial/sqlite-jdbc/3.55.0.0/) | [SQLite 公有领域](https://www.sqlite.org/copyright.html)，[驱动 Apache-2.0](https://github.com/xerial/sqlite-jdbc)，均近期发布。现版已覆盖 B-tree 和 FTS5。用同一 JDBC 连接核对 `sqlite_version()` 及实际建表，避免误用系统 SQLite 版本 |
| [OpenCC4J](https://repo.maven.apache.org/maven2/com/github/houbb/opencc4j/1.14.0/) | 1.14.0，2025-09-05，同最新 | Apache-2.0，[仓库](https://api.github.com/repos/houbb/opencc4j) 未归档，最近推送 2025-09。复用繁简映射，多对一仍需保留原文 |
| [pinyin4j](https://repo.maven.apache.org/maven2/com/belerweb/pinyin4j/2.5.1/pinyin4j-2.5.1.pom) | 2.5.1，2016-03-15，同最新 | **许可声明冲突**。POM 写 BSD，同版本 [sources.jar](https://repo.maven.apache.org/maven2/com/belerweb/pinyin4j/2.5.1/pinyin4j-2.5.1-sources.jar) 的 [PinyinHelper.java 文件头](https://raw.githubusercontent.com/belerweb/pinyin4j/master/src/main/java/net/sourceforge/pinyin4j/PinyinHelper.java) 写 GPL-2.0-or-later。分发前须核实授权和字典来源，不能仅按 BSD 处理。[仓库](https://api.github.com/repos/belerweb/pinyin4j) 最后推送 2025-06，长期未发版。现有用途为表外回退 |
| [Kuromoji IPADIC](https://repo.maven.apache.org/maven2/com/atilika/kuromoji/kuromoji-ipadic/0.9.0/) | 0.9.0，2015-09-09，同最新 | [父 POM 为 Apache-2.0](https://repo.maven.apache.org/maven2/com/atilika/kuromoji/kuromoji/0.9.0/kuromoji-0.9.0.pom)，字典另核。[仓库](https://api.github.com/repos/atilika/kuromoji) 最后推送 2023-01。用于 [JapaneseRomanizer](../../backend/src/main/java/com/neko/music/util/JapaneseRomanizer.java)，不能把 FTS 的读音表耗时归给它 |
| [HikariCP](https://repo.maven.apache.org/maven2/com/zaxxer/HikariCP/7.1.0/) / [Lettuce](https://repo.maven.apache.org/maven2/io/lettuce/lettuce-core/7.9.0.RELEASE/) | 7.1.0（2026-06-14）及 7.9.0.RELEASE（10-14），同稳定版，排除 8 beta | 分别 Apache-2.0、MIT。年内有正式版。MySQL 连接池排队应计入接口时延，不能假定 Redis 会缓存每次搜索 |
| [Jetty](https://jetty.org/download.html) / [Servlet API](https://repo.maven.apache.org/maven2/jakarta/servlet/jakarta.servlet-api/6.1.0/) | [12.1.16，2026-12-04](https://repo.maven.apache.org/maven2/org/eclipse/jetty/jetty-server/12.1.16/) 及 6.1.0（2024-05-24），同稳定版 | Jetty [EPL-2.0 或 Apache-2.0](https://repo.maven.apache.org/maven2/org/eclipse/jetty/jetty-project/12.1.16/jetty-project-12.1.16.pom)，Servlet EPL-2.0 或 GPLv2 加 Classpath 例外。6.2 M2 为预发布。保持项目 EE10 接口，不依赖 6.1 新增方法 |
| [Jackson Databind 2.x](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-databind/2.23.1/) / [JUnit Jupiter](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/6.1.3/) | 2.23.1（2026-12-13）、6.1.3（08-07），同各自稳定线。[Jackson 3.3.1](https://repo.maven.apache.org/maven2/tools/jackson/core/jackson-databind/3.3.1/) 同日另坐标发布 | Apache-2.0、EPL-2.0。均有年内正式版。3.x 需单独迁移，JUnit 仅测试，排除 6.2 M1 |
| Lucene / ICU4J 候选 | POM 未直接引入。[Lucene 10.6.1，2026-12-08](https://lucene.apache.org/core/corenews.html)、[ICU4J 79.1，10-22](https://repo.maven.apache.org/maven2/com/ibm/icu/icu4j/79.1/icu4j-79.1.pom) | 近期发布。Lucene [Apache-2.0](https://lucene.apache.org/) 且[要求 Java 21+](https://lucene.apache.org/core/10_6_1/SYSTEM_REQUIREMENTS.html)，现有 Java 满足最低要求。部分机制另引 10.3.1 API，10.6.1 已核对 OSA 与编辑上限。ICU4J 为 Unicode-3.0，可候选完整大小写折叠。未验证整包迁移、内存和收益，均不据此引入 |

**复核方法与交付限制。** 用上表 Maven 版本目录的上一级 `maven-metadata.xml` 检查历史版本，按正式发布过滤再核对该版本 POM、父 POM 与官方发布页。`release` 标签也可能指向候选版，例如 [JUnit](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/maven-metadata.xml)。npm 查看注册表时间并以已装版本为实测依据。仓库的 `pushed_at` 只说明活动时间，不能据此推定安全支持期限。此表覆盖文本检索及直接运行、构建、验证路径，不对未使用的分布式服务、模型、音频处理或整棵传递依赖作审计。

[根许可](../../LICENSE.txt) 为 AGPLv3 文本，[README 示例](../../README.md#L54) 标注 only，部分 [搜索源码](../../backend/src/main/java/com/neko/music/search/Analyzer.java#L4) 标注 or-later。按共同的 v3 边界评估，保留原声明、版权、许可证和适用 NOTICE，网络提供修改版服务需落实[第 13 条源码提供义务](https://opensource.org/license/AGPL-3.0)。MIT、Apache-2.0 等按对应条件保留声明。开源例外、词典、随包原生库和厂商 JDK 应按发货制品逐项核实。这里没有变更项目许可、为尚未核清的授权背书或要求升级依赖。
