# 09　变更清单

基线 `b69b37db53b9918242aeed0189d96b0c0b989829`。送审分支为 `perf/music-search-evaluation`。本次未删除业务文件。Java 路径前缀为 [backend/src/main/java/com/neko/music](../../backend/src/main/java/com/neko/music)。

| 变更 | 作用和定位 |
| --- | --- |
| 新增 [TitleIndex.java](../../backend/src/main/java/com/neko/music/search/TitleIndex.java) | `create / put / delete` 维护标题和片段。`normalize / alias / direct / prefix / lookup / expand / changed / rank / distance` 负责键、候选、时限、待写合并与 OSA 验证 |
| [FtsStore.java](../../backend/src/main/java/com/neko/music/search/FtsStore.java) | v7 → v8，DocTokens.rawTitle、ensureSchema、put、delete、titles、timed，保持正文列序 |
| [SearchIndexBuilder.java](../../backend/src/main/java/com/neko/music/search/SearchIndexBuilder.java) | buildDoc 保存原始标题、英文歌手缩写。刷新异常在 close 前 rollback |
| [SearchSession.java](../../backend/src/main/java/com/neko/music/search/SearchSession.java) | withSession、titles、supplement，共享生命周期锁、读池与有限等待。不同模式隔离缓存，补查跳过全词典枚举 |
| [SearchIndexService.java](../../backend/src/main/java/com/neko/music/service/SearchIndexService.java) | searchTitles、pendingIds、onMusicChanged、supplement、ensureIndexerLocked，显式区分未就绪与零命中 |
| [MusicSearchHandler.java](../../backend/src/main/java/com/neko/music/handlers/MusicSearchHandler.java) | searchMusic、indexedResults、mergeCombined、mergeIndexSearchResults，编号冲突、批量回表、词条和歌词补查、稳定排序 |
| [ConfigManager.java](../../backend/src/main/java/com/neko/music/config/ConfigManager.java)、[SystemSettingRegistry.java](../../backend/src/main/java/com/neko/music/config/SystemSettingRegistry.java) | `search_index.title_lookup` 布尔项，出厂 true，可热切换。没有修改 config.yml |
| [SiteHeader.vue](../../frontend/src/layouts/SiteHeader.vue) | 立即取消旧联想、清理计时器和展示、按键合成保护。保留正式搜索页原有请求隔离 |
| [API 文档基线](https://github.com/FantasyNetworkCN/NekoMusicDocs/blob/e91ff691ca2eb5cafff5f5f7b8415b89465b7375/README.md) | [独立文档补丁](evidence/NekoMusicDocs.patch) 说明数字冲突和长度语义，已对 e91ff69 检查可应用性。该补丁供文档仓库单独审阅，本 PR 保留原子模块指针 |
| 后端测试 | 新增 [TitleIndexTest](../../backend/src/test/java/com/neko/music/search/TitleIndexTest.java)，扩展 [SearchIndexBuilderRefreshTest](../../backend/src/test/java/com/neko/music/search/SearchIndexBuilderRefreshTest.java)、[SystemSettingRegistryTest](../../backend/src/test/java/com/neko/music/config/SystemSettingRegistryTest.java) |
| 复现及报告 | [bench](bench/README.md) 下的模拟库生成、处理器与候选试验、全序重放、响应、UI、增量与统计脚本。[evidence](evidence/metrics.md) 下的脱敏逐项记录、汇总及失败。00–11 共 12 份决策文档 |

没有增加生产依赖、修改主库表、替换 Music ID、变更接口路径或 JSON 结构。没有改变批量歌单导入、音频指纹、SDK、第三方补库、播放和权限模块。旧引擎的查询和评分保留。共享的读连接等待上限、128 码点保护、v8 索引与补充歌手词元在关掉标题开关后仍在。要逐字节恢复旧实现需切换二进制和索引文件，见 [10](10_ROLLBACK_GUIDE.md)。
