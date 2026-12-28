# Apple Music 歌单导入（Web）

主站只读取 Apple Music 官方歌曲元数据，复用外部歌单导入的站内匹配、歌单权限、SSE 及 Fetch 扩展点。下载及入库由独立 [NekoMusic-plugin-Fetch](https://github.com/hachimineko/NekoMusic-plugin-Fetch) 处理；未安装或不可用时，站内未命中的曲目报告失败。下载功能须由运营方确保具有相应授权。本改动不包含音频下载、DRM 处理或模型。

管理员须在系统设置中配置合法的 Apple Music 开发者令牌（默认空，未配置时本功能不可用）。在「我的歌单」点击「导入 Apple Music 歌单」，可选择公开分享链接或已授权的私人资料库歌单。如果 Apple 返回收藏歌曲歌单，可选择它导入；不能将整个资料库误称为收藏歌曲。私人模式需由同一 MusicKit 应用取得有效的 Music User Token，当前版本不包含 Apple ID 登录或 MusicKit 自动授权界面。不会保存用户令牌到本机或歌单。

依据 Apple 官方文档：
- [Get a Catalog Playlist](https://developer.apple.com/documentation/applemusicapi/get-a-catalog-playlist)
- [Get All Library Playlists](https://developer.apple.com/documentation/applemusicapi/get-all-library-playlists)
- [Get a Library Playlist's Relationship Directly by Name](https://developer.apple.com/documentation/applemusicapi/fetch-a-relationship-on-this-resource-by-name-5l22w)
- [User Authentication for MusicKit](https://developer.apple.com/documentation/applemusicapi/user-authentication-for-musickit)
- [Add resource to favorites](https://developer.apple.com/documentation/applemusicapi/add-resource-to-favorites)：收藏歌曲属于 Favorite Songs 歌单；读取仍以 Apple 实际返回的资料库歌单为准。

## 客户端接口

均为 POST，须使用 NekoMusic `Authorization: <token>`，正文 `application/x-www-form-urlencoded`；不要将 Apple 用户令牌放入 URL。响应不缓存。

### 1. 读取私人资料库歌单

`POST /loser/apple/library`

表单字段：`musicUserToken`（必填，Apple MusicKit 用户授权令牌）。

成功（HTTP 200）：
```json
{"success":true,"data":{"playlists":[{"id":"p.example","name":"Favorite Songs"}]}}
```

失败示例：`{"success":false,"message":"Apple Music 歌单读取失败，请检查链接、授权或稍后重试"}`。

### 2. 导入选中的歌单

`POST /loser/apple/pull`

| 字段 | 说明 |
| --- | --- |
| mode | catalog（公开分享链接）或 library（私人资料库） |
| playlistUrl | catalog 模式必填，Apple Music 歌单 HTTPS 分享链接 |
| playlistId | library 模式必填，从上一步选择的 ID |
| musicUserToken | library 模式必填 |
| targetPlaylistId | 目标为本人已有站内歌单时必填 |
| targetPlaylistName | 新建目标歌单时必填 |

成功（HTTP 200）：`text/event-stream`，沿用现有 start / track / progress / done / error 协议，source 为 apple；曲目 sourceId 为可取得的 Apple 目录歌曲 ID，无目录 ID 时为空，按歌名与歌手匹配。

失败示例：`{"success":false,"message":"请先登录 NekoMusic"}`。

状态码（两接口）：200 成功，400 参数无效或歌单为空，401 未登录，403 无权修改目标歌单（pull），415 正文格式不支持，429 暂忙，500 目标创建或进度流失败（pull），502 Apple 元数据读取失败，503 未配置服务。实际结果以 SSE 逐曲及汇总事件为准。

本次交付仅进行静态代码审查，未执行构建、测试或部署。既有网易云、QQ、酷狗、汽水、落雪导入接口不变。桌面及 Android 子模块未修改。
