# Apple Music 歌单导入（Web）

入口位于「我的歌单 → Apple Music」。客户端先让用户确认来源和目标歌单，服务端按来源顺序追加站内曲目并去重。导入后站内歌单可以被搜索到，Apple 上的隐私设置不会随歌单转移。

## 本地资料库

此方式无需配置 Apple 开发者账户。可直接粘贴每行一首的“歌名 - 歌手”，或选择以下文件。

- [Apple 数据和隐私](https://privacy.apple.com/) 提供的 Apple 媒体服务信息 ZIP。浏览器从压缩包中读取歌曲与歌单清单。Apple 准备数据可能需要数天。
- 解压后的 `Apple Music Library Tracks.json` 和 `Apple Music Library Playlists.json`。同时选择两个文件可以按歌单导入，只选 Tracks 文件可以读取资料库歌曲。
- [iTunes 导出的资料库 XML](https://support.apple.com/zh-cn/guide/itunes/itns2998/windows) 或带歌名、歌手两列的制表符分隔文本。XML 中标注为收藏的歌曲也可单独选择。

原文件留在浏览器。只有用户点击开始导入后，网页才向 `POST /loser/apple/pull` 提交 JSON 格式的歌名、歌手和目标歌单。每批最多 500 首。大歌单请保持网页打开，等上批结束后页面会自动继续。收到目标歌单 ID 后若连接中断，可在当前弹窗中重试。所有曲目仅匹配站内已有音乐，未匹配清单可在完成后展开查看。

## 分享链接与在线授权

在线导入需要[配置 MusicKit](../README.md#apple-music-歌单导入)。公开歌单可直接粘贴链接。私人歌单由 MusicKit JS 在 Apple 窗口中请求用户授权，无需手动输入令牌。网页只列出 Apple 实际返回的资料库歌单，不将全部资料库歌曲视作收藏。在线导入会优先匹配站内曲库，缺失歌曲可由已启用的扩展补全。

## 客户端接口

- [初始化 Apple Music 网页授权](https://github.com/FantasyNetworkCN/NekoMusicDocs#9-初始化-apple-music-网页授权)
- [读取 Apple Music 资料库歌单](https://github.com/FantasyNetworkCN/NekoMusicDocs#10-读取-apple-music-资料库歌单)
- [本地清单与在线歌单导入](https://github.com/FantasyNetworkCN/NekoMusicDocs#11-导入-apple-music-歌单)
- [SSE 进度与结果](https://github.com/FantasyNetworkCN/NekoMusicDocs#12-sse-事件)
