# 01 现有音乐搜索架构审计

审计对象为 NekoMusic 提交 `b69b37db53b9918242aeed0189d96b0c0b989829`。以下行号固定到该版本，描述改造前行为。代码能证实控制流、数据结构与配置默认值。复杂度及规模判断标为 **ESTIMATED**，未引用生产数据、执行计划或线上延迟。

**最影响正确性的环节是候选集。** 普通歌名先按每个词的创建时间窗口取候选，再判断完整标题。进入候选的精确标题有最高档分数，但老歌可能在打分前被截掉。纯数字又有独立的 ID 短路。已有 SQLite FTS5 倒排索引，常见的短词命中仍只走主库 SQL。把最终排序换成更复杂的公式无法找回这些缺失的候选。

## 1. 从输入到响应

下文 `W/` 代表 `frontend/src/`，`J/` 代表 `backend/src/main/java/com/neko/music/`。两个反复引用的文件用 `H` 表示 `J/handlers/MusicSearchHandler.java`，用 `R` 表示 `J/service/MusicSearchRanker.java`。可在仓库根目录复核任一段。例如查看候选 SQL 的方式如下。

```sh
git show b69b37d:backend/src/main/java/com/neko/music/handlers/MusicSearchHandler.java | nl -ba | sed -n '268,383p'
```

| 阶段 | 源码定位与调用 | 可观察行为 |
| --- | --- | --- |
| 输入联想 | `W/layouts/SiteHeader.vue` 126–174、265–270，`onSearchInput → fetchSearchResults` | 非空输入停止 500 ms 后，向 `POST /api/music/search` 发 JSON `{"query":"…"}`。定时器取消尚未发送的请求。`searchSeq` 在发起下一次请求、清空或提交时递增，旧响应可能在新词防抖期间显示。这里没有中止已发请求。 |
| 提交与直达 | 同文件 `performSearch` 164–174 → `W/router/index.js` 193–195 → `W/views/SearchResultsView.vue` 41–52 | 回车取消定时器，导航到 `/search?q=…`。路由解码后取第一个 `q` 并去首尾空白。直达结果页绕过联想等待。 |
| 结果页 | `W/composables/useSearchResults.js` 4–34、38–96，`useSearchResults → watch → load → search` | 忽略空值及字面量 `undefined`。并行 POST 单曲、歌单、歌手三个接口，单曲及歌手可带 token。换词或卸载时中止旧轮并在写回前检查信号。单曲有结果即可显示，空态要等分类完成。浏览器中止不保证已开始的 SQL 或外部插件停止。 |
| 服务入口 | `J/Main.java` 134、291–321、355–386，`J/handlers/ServletRegistrar.java` 23、56–57、332–333、360–361，`register` | Jetty 工作线程经审计、语言、安全头、IP 限流、来源限制、SEO、缓存控制及插件绝对路由过滤器。默认单曲路径映射 `MusicSearchHandler`，其余两类独立。 |
| 单曲处理 | `H` 70–133、169–185、733–742，`doPost → handleQuerySearch → searchMusic → writeSearchResponse` | 一次读取 UTF-8 请求体，`query` 和非空 `items` 必须二选一，否则 400。单曲成功返回原始字段并按用户权限修正 `playable`。零命中为 HTTP 200、`success=false`、`results=null`，结果页映射为空数组。 |
| 旁路与副作用 | `H` 109–166、181–185、660–673，`J/service/AdminMusicIngestService.java` 171–207，`J/service/UserSearchHistoryService.java` 25–63 | `items` 顺序调用 `findBestLocalMatchForBatchItem`，未命中保留空位，`toSearchMusic` 将此路径的 `playable` 设为真，播放接口仍会复核。单曲有结果且认证成功时 `recordAsync` 异步记历史，独立单线程、队列 2048、满时丢弃。 |

另两类查询会占用主库。`J/handlers/SearchArtistsHandler.java` 79–183 的 `searchArtists` 用歌手及变体的包含条件分组计数，取一个歌手后按歌手名拉取全部曲目，第二条 SQL 无 `LIMIT`。`J/handlers/SearchPlaylistsHandler.java` 29–69 调 `J/service/PlaylistService.java` 608–677 的 `searchPlaylists`，按歌单名称、拼音等或描述匹配。歌单日志「0 个歌单」不能证明单曲未命中。应分开记录联想等待、单曲 API 和结果页各分类的耗时。

## 2. 主库、身份与排序

### 数据和 ID 的来源

- `J/database/DatabaseManager.java` 31–49、72–137，`init / initializeTables`。HikariCP 连接 MySQL。`music.id` 为 `INT AUTO_INCREMENT PRIMARY KEY`，歌名、歌手、专辑各 `VARCHAR(255)`。另存时长、格式、音质、语言、标签、时间及七个检索列。建表声明了标题拼音及其首字母、歌手拼音、标题和歌手单词首字母的前缀索引，以及创建时间、播放数、歌手索引。该 DDL 没有独立的标题等值索引、标题唯一约束或标题别名表。`music_lyrics.music_id` 是级联删除的主外键，保存原文、纯文本、摘要、格式、占位标记、大小及时间。
- `J/service/AdminMusicIngestService.java` 135–145、507–520 的 `insertMusicToDatabase` 调 `J/service/MusicIngestSupport.java` 53–81 的 `insertMusicRow`，省略 ID 插入，再用 `RETURN_GENERATED_KEYS` 及 `getInt(1)` 取回真实主键。另见 `J/handlers/MusicManagementHandler.java` 253–278、352 和 `J/handlers/AdminUploadAuditHandler.java` 233–245。`J/util/MusicPinyinColumns.java` 25–34 的 `bind` 预计算标题与歌手的全拼、拼音首字母、单词首字母及专辑全拼，具体见 `J/util/PinyinUtil.java` 35–84、139–169。搜索结果沿用原名和 ID，不按标准化标题合并同名曲。
- `H` 195–218、685–729 的 `parseMusicId → findMusicById` 只接受 1–9 位、首位非零的 ASCII 数字。主键存在就仅返回该行，未命中才按名称继续。若 ID 520 与另一首标题为 `520` 的歌共存，输入 `520` 会直接返回前者。`5:20` 不进入 ID 路径。`001` 也不会作为 ID 1 查询。

### 召回、筛选和排序的真实次序

1. **预处理。** `R` 36–57、97–131、168–232、746–792 的 `MetadataQuery → splitTerms` 先压缩 Unicode 空白。完整标题比较使用 `Locale.ROOT` 小写。普通分词移除特定括号内的翻唱、伴奏等限定语，按空白、连字符、冒号等分隔，保留英文撇号。按原词去重，至多 6 词。无 CJK 且至少 4 个拉丁词的长句整体保留。词表为空时 `H` 195–200 直接返回，仅由分隔符组成的标题没有机会进入完整标题比较。
2. **SQL 初筛。** `H` 39–66、268–383 的 `collectScoredCandidates → buildCandidateSql / bindCandidateTerms` 构造一条 `UNION ALL` 语句，每词一个分支，在标题、歌手、专辑列做 `LIKE '%词%'`。`J/util/ChineseConverter.java` 76–116 的 `getFullSearchVariants` 提供原文及繁简变体。含 ASCII 字母或数字再匹配七个预计算列。每分支 `ORDER BY created_at DESC LIMIT 150`，普通查询最多返回 900 行给 Java，按 ID 用 `HashSet` 去重。这个上限约束返回行，无法约束检查行。`H` 46–51 和 `J/service/MusicPlayabilityService.java` 64–67 的 `playableSelect` 还投影了播放状态相关子查询。
3. **时间式标题。** `R` 97–111、179–221 与 `H` 52–61、275–284 仅把整体匹配 `[0-9]{1,2}[:：][0-9]{2}(am|pm)?` 的输入作为一词，大小写不敏感。专用 SQL 匹配两种冒号、校验数字边界，先按相等、前缀、其他命中分档，再按时间与 ID 取 150。Java 再校验。`5:20` 可命中 `5:20AM`，排除 `15:20`、`5:200`。并无普遍的去标点或数字读法等价规则。
4. **文本与拼音。** `R` 72–89、207–254、347–364、455–486、514–537、648–712。`MetadataQuery.match` 先判完整标题，再用 `scoreConfident`。原文标题相等、前缀、包含权重 100、80、60，简化后为 95、75、55。`pinyinMatch` 检查单词首字母、全拼、拼音首字母，预计算列存在时能用 `RYD` 匹配 `Rage Your Dream` 的单词首字母。`your` 等低信息词不能独立支持弱包含，但完整标题可先命中。CJK 内部子串需至少两码点且覆盖至少一半。拉丁词边界前缀另判，普通内部子串至少三码点且覆盖至少一半。前缀与完整等值另有规则。
5. **多词与顺序。** `R` 605–645、742–744 的 `bestConfidentRoleAssignment` 为每词枚举歌名、歌手、专辑三种角色，每词必须有可信匹配。同一角色取最高分，按 `标题分 × 10000 + 歌手分 × 100 + 专辑分 + 命中词数 × 100` 排序。普通多词可换序，不要求邻接。若没有得分结果，`H` 224–230、334–341 与 `R` 262–288、310–326、373–377、794–814 才对 4–10 个 CJK、假名或谚文码点尝试二分，每段至少两字，正反尝试歌名和歌手。最多 7 个拆法、14 个去重前片段，另走一次 SQL。
6. **有条件补召回。** `H` 232–243、404–495、527–657 与 `R` 384–397。若无元数据结果或允许歌词才调 `mergeIndexSearchResults`。`wholeQueryStrength` 单独计算整串强度，达到 80、纯数字或无字母数字时关闭歌词。含 CJK 需超过 6 个。拉丁词至少 3 个、去重有效词至少 2 个，3 词需 12 个字母，4 词起需 10 个。其余脚本至少 2 词、8 个字母或数字。索引元数据回表后仍需 `metadata.match` 得正分，精确标题会关闭歌词。歌词另查、排除已有 ID、设 `lrc=true`，按查询长度特征给 25、35 或 45 分。
7. **最终输出。** `H` 245–258、404–481、497–526。每个索引范围请求 80 条，按 ID 批量回表。最终按业务分降序取 50，BM25 没有直接加进末轮分数。`R` 168–172 让完整歌名得 2,000,000 分，保证已召回的完整标题领先普通匹配。同分保留遇到顺序，普通 SQL 只按创建时间排序，没有最终 ID 平局规则。若短词有 150 首更新的前缀曲目，较老的精确标题可能被窗口挡住，且不触发索引。此为代码可构造的反例，未认定线上发生频率。

## 3. 本地索引、字符处理和容错

以下 Java 文件均在 `J/search/` 下。

| 层 | 定位与方法 | 代码事实 |
| --- | --- | --- |
| 存储与映射 | `FtsStore.java` 58–74、152–197、232–280、357–376、691–708，`ensureSchema / allocateDocId / put / resolveTrackIds` | schema 7。SQLite FTS5 无内容倒排表 `search_fts`，`unicode61` 分词，`search_meta` 存版本与语言画像。`search_docs.doc_id` 为内部整数主键，`track_id` 为唯一文本。`rowid = doc_id`。全建从 1 分配，增量按已有最大值加一，更新沿用旧 ID。 |
| 建文档 | `SearchIndexBuilder.java` 468–519，`buildDoc / resolvePlainText` | `track_id = String.valueOf(music.id)`。占位歌词不入词元，优先 `plain_text`，缺少时从 neko-v1 或 LRC 提取。12 列覆盖标题、歌手、专辑、歌词、拼音、首字母、元数据读音等。翻译、罗马字歌词、文件名列在本构建器写空。 |
| 标准化 | `Analyzer.java` 35–38、133–164、238–291、303–396，`analyze / analyzeQuery / normalize / splitSegments` | 分析器版本 13。逐码点查兼容映射、去组合音标、折叠重音与异体、转小写及简体。标点断段，文字与数字分段。该处理与 SQL 和 Java 完整标题比较不同，不能据此声称端到端完整 NFKC 或 Unicode Case Folding 等价。 |
| 多语言 | `Analyzer.java` 133–164、262–291，`JapaneseReadings.java` 75–126，`SearchIndexBuilder.java` 468–495 | 汉字按码点先发相邻二元组再发单字，产生拼音及首字母。假名、谚文也生成二元组及单字，另有 `readingBigrams` 读音特征。语言或假名信号控制元数据汉字读音扩展。查询尝试拼音切分及跨语言候选。 |
| 查询 | `SearchQuery.java` 31–44、96–167、338–406，`compileMatch / lexicalBranch / pinyinBranch / initialsBranch` | 词法、拼音、首字母多分支，元数据与歌词列分域。连续 CJK 二元组组成有序短语，其余词块用 AND。符合条件的末词至少 3 字符可前缀匹配，首字母末词阈值为 2。多音节拼音先试顺序短语，直接输入有效多音节拼音时，宽松轮允许换序及部分声母、韵母替换。没有统一施加于所有字段的全串顺序距离。 |
| 多轮召回 | `SearchSession.java` 361–446、473–548，`executeUncached / merge / executeMatch` | 先主查询，命中不足才按条件逐轮尝试宽松拼音、日韩读音、跨语言、ASCII 及 CJK 容错。跨语言跳过歌词。读音可按 `ReadingRanker.java` 24–52 的 `score` 以开头匹配、包含等档位重排。`J/service/SearchIndexService.java` 120–155 和 `H` 415、460 设置 `fuzzy=true`、`minExact=1`，首轮已有一条就可结束，此处计数包含非标题等值命中。 |
| 容错 | `SearchQuery.java` 39–44、88、278–325、427–542、629–689，`FuzzyVocabulary.java` 25–92 | ASCII 小写字母或数字词生成删除、邻位交换及表内替换候选。`vocabularyExpressions` 在排序词典上二分查前缀区间，小区间至多 32 词逐项 `withinOne`，大区间用前缀表达式。默认模糊参数 500。纯 CJK、假名或谚文取 2–64 码点删除或换位，默认上限 200。未对全库每首歌做通用编辑距离。 |
| 排名与回表 | `FtsStore.java` 60–74、325–350，`SearchSession.java` 485–518，`H` 404–526 | `MATCH → bm25 → ORDER BY score → LIMIT`。标题、歌手、专辑、歌词权重分别为 4、3、2、1.5。`candidateCap=5000` 是历史参数，SQL 没有用它预裁剪。命中文档经 `rowid → track_id → parseTrackId → music.id IN (…)`。无效、缺失或已删除 ID 跳过。能被容错召回的曲目仍可能在元数据复核时被过滤。 |

基线中有查询缓存、状态映射和 ID 去重等哈希结构，有 FTS5 倒排及有序词典二分。沿以上歌名调用链未见常驻的完整标题到多 ID 哈希索引、应用层标题 FST 或 Trie。该结论只覆盖本仓库的查询代码。

## 4. 加载、缓存和并发一致性

- **启动与调度。** `J/Main.java` 259–261 → `J/service/SearchIndexService.java` 89–114、251–310 的 `start / ensureIndexerLocked / runScheduledRefresh`。`J/config/ConfigManager.java` 155–157、470–480、694 默认启用 `data/search.db`，固定延迟 300 秒，可配置为 0 关闭周期刷新。单写线程队列 512，满时告警丢弃。定时线程直接调用 `refresh`，与写线程通过 `J/search/SearchIndexBuilder.java` 87–116、244–303 的同步方法串行。
- **扫描与更新。** `SearchIndexBuilder.java` 54–57、116–224、386–460、573–593。文件缺失、版本不符或强制全建时重建。增量 `refresh` 用 `J/search/FtsStore.java` 529–551 的 `loadState` 装入全量状态。`scanTracks` 通过流式 MySQL 左连接读取每首歌及歌词元数据，计算标题、歌手、专辑、语言、歌词摘要、占位、大小与格式的 64 位指纹。`seen` 查删除，`changed` 收集改动，`loadDetails` 每批 200 首才读原文和纯文本。无变化时保留缓存。仅手动修改 `plain_text` 而未改变指纹字段时，该检测可能漏掉变化。
- **单曲事件。** `J/handlers/MusicManagementHandler.java` 148–169、352、446，`J/service/MusicIngestSupport.java` 117–123 与 `J/service/AdminMusicIngestService.java` 135–145 通过 `notifyMusicChanged` 通知。`J/service/SearchIndexService.java` 78–86、158–192 → `J/search/SearchIndexBuilder.java` 244–333 的 `refreshOne / removeOne`。按主键复读详情及单条索引状态，行消失则删除，变化则重写，提交后清缓存。存在写入延迟、失败回滚及队列满丢失的窗口。周期任务可补偿，未设置严格的最大可见延迟。
- **发布。** `J/search/FtsStore.java` 152–197、581–606、710–735，`J/search/SearchSession.java` 123–150、254–274。增量走 WAL，默认每 500 次写操作可提交一次。全建写临时文件，持生命周期写锁关闭本进程读会话，执行 checkpoint、同步及 `Files.move(..., REPLACE_EXISTING)`。没有显式请求 `ATOMIC_MOVE`，代码本身不足以保证跨文件系统或多进程切换。主库扫描、详情回读、SQLite 提交及结果回表也不处于同一事务。
- **读缓存。** `J/filter/CacheControlFilter.java` 28–42 的 `doFilter` 给 API 设置 `no-store`。 `J/search/SearchSession.java` 44–73、123–232、314–359 的 `run → borrow → execute`。公平信号量限制 1 到 4 个读会话，先借连接再查池共享的 128 项访问序 LRU。单次结果超过 500 条不缓存。键含去首尾空白并小写的查询、范围、条数、偏移、模糊开关、最低命中数、候选参数及分析器版本。`data_version` 变化或主动失效清结果及词典，代次检查防旧请求写回。未命中时锁外计算，同键并发可重复。`J/search/FtsStore.java` 409–434 的 `loadFuzzyVocabulary` 从 `fts5vocab` 提取排序去重的 ASCII 词，按需共享。缓存命中仍须执行前置 MySQL 初筛及必要回表。
- **不一致的表现。** `H` 204–258、404–481 与 `J/service/SearchIndexService.java` 134–155。主库连接覆盖索引查询及等待过程。索引不可用或失败会退回已有结果，主库查询异常也可能记录错误后返回空。回表能挡住不存在的 ID。歌词命中仅回读音乐行，未复核歌词正文，更新窗口可能短暂保留旧歌词命中。没有从源码确认发生过串歌。外部缓存、播放地址或前端状态必须保存 `music.id`，重建会重新分配内部 `doc_id`。

## 5. 展示、播放与插件边界

1. `W/views/SearchResultsView.vue` 93–124、337–369 中 `playFromResult → toTrack` 保留 `id`，过滤不可播项后调用 `playTracks`。联想入口为 `W/layouts/SiteHeader.vue` 176–188 的 `selectResult`。`W/composables/usePlaybackBridge.js` 188–211、241–259 发出 `playerCommand`。`W/components/GlobalPlayer.vue` 184、892–922、1417–1432、1525–1563、1776 的 `handlePlayerCommand → switchToTrack → refreshAudioSrc` 按曲目 ID 请求媒体地址，序号保护切歌，写入音频元素。歌词另走 1012–1027 的 `loadLyrics`。
2. `W/utils/mediaUrl.js` 17–35 的 `resolveMediaUrl` 用 `no-store` 请求 `GET /api/music/file/{id}`。`J/handlers/ServletRegistrar.java` 171–176 → `J/handlers/MusicFileHandler.java` 47–57、70–129 的 `doGet` 复核曲目及播放权限，调 `J/service/MusicQualityService.java` 57–89、117–125 的 `resolveAudio / publicUrl`，返回 `data.url` 并记录播放。`J/util/MusicAssetLocator.java` 26–35、47–76、312–330 按扩展名优先级找 `Music/{id}.*` 或 `Music/derived/{id}/`。`J/handlers/MediaMusicHandler.java` 22–125 的 `doGet / resolveFile / send` 对 `/media/music/{id}/…` 再检查权限与路径，支持条件请求和字节范围。
3. `J/plugin/runtime/PluginManager.java` 74–96 的 `initialize` 从部署目录加载已启用的 JAR。`J/filter/PluginAbsoluteRouteFilter.java` 29–50 可按请求方法及路径接管，启用字节码代理时 `J/plugin/runtime/PluginMethodDispatcher.java` 30–60 的 `enter / exit` 还支持取消调用、替换结果。`J/plugin/runtime/PluginMusicIngestImpl.java` 30–72 的 `ingest` 先查同名重复，命中就返回已有行及重复标记。后续 `J/service/AdminMusicIngestService.java` 100–106、439–504 还能基于标题变体、核心标题、歌手等拒绝重复。两套匹配规则独立，允许「搜不到但查重命中」。现场日志能说明曾有外部补全及重放，无法从该提交确定外部插件的触发条件、生产启用状态或每次失败都访问第三方。

## 6. 成本、重复开销与规模边界

**ESTIMATED，静态推导。** `N` 为曲库行数，`L` 为检查的字段文本长度，`T` 为普通词数，`C` 为进入 Java 的去重候选数，`M` 为索引命中数，`V` 为词典大小。以下是增长风险与验证优先级，不能当作实测时延或容量。

| 路径 | 成本和证据 |
| --- | --- |
| 主库查歌 | ID 可走主键点查。普通 SQL 的前导通配符与时间分支的函数、正则缺少直接标题等值定位。冷门或空结果可能逐分支检查 `O(N)` 行，固定查询模式下按扫描字符量可达 `O(T × N × L)`。热门词可能按时间提前取够。实际读行、排序与索引选择应以各分支执行计划核实。Java 在线路径没有把全库歌曲加载后逐首打分。见 `H` 52–66、268–383、706–717。 |
| 重复工作 | `H` 288–330、344–383、429–443、717–752 与 `R` 239–254、347–364、384–396、417–419、455–485。构建 SQL 与绑定参数重复生成变体。每候选创建模型、三组匹配数组，按词与字段重复转小写及简体，再算整串强度。`mapMusicRow` 对非空标题、歌手、专辑和时间分别重复调用 JDBC getter。索引元数据先回表再排除已有 ID。`mapMusicRow` 在淘汰候选前已调用 `coverApiUrl`。`J/util/MusicAssetLocator.java` 26–30、183–184、196–246 仅对非空版本缓存 5 分钟，冷候选还会探测封面或音频文件并读属性。 |
| 候选评分与排序 | `R` 605–645 枚举最多 `3^6 = 729` 种角色组合，每种最多检查 `T` 项，可提前退出。普通候选角色分配上界 `O(C × T × 3^T)`。`H` 245–250 全排序再截断，最坏 `O(C log C)`，并非流式 Top-K。 |
| 索引和词典 | `FtsStore.search` 的 LIMIT 不保证只评分 80 个文档。高频词的 `M` 可接近 `N`。`loadFuzzyVocabulary` 冷建需遍历筛选词并保留 `O(V)` 个词，热查按变体二分。`SearchQuery.java` 629–659 逐位置复制字符串，固定替换表下长度 `q` 的 ASCII 词生成变体可能产生 `O(q²)` 字符分配。 |
| 周期维护 | `SearchIndexBuilder.refresh` 每轮扫描全曲库，指纹按字段总字节增长。即使零变化也要维护全量状态及 `seen`，额外堆随 `N` 线性增长。详情分批控制歌词峰值，无法去掉这部分 `O(N)` 内存。 |

**规模判断。** 百万行应先测低命中 `LIKE`、歌手聚合、封面冷读及连接等待。亿级应先核算周期全扫描、状态集堆占用、词典、倒排高频命中及重建空间，特别是并发时 Jetty、主库连接与最多四个索引读会话的排队。具体哪个先饱和取决于数据和硬件。百亿级已有确定的容量障碍。十位数字无法走 ID 快捷路径，有符号 `INT` 及 Java `int` 的正值上限 2,147,483,647 也小于百亿。必须联动验证主外键、JDBC、API、索引映射、播放和文件定位的 ID 类型，单改内部文档号无法消除此限制。
