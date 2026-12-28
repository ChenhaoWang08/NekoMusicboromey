# Apple Music 歌单导入 API

本功能读取 Apple Music 歌单的曲目元数据，并匹配 NekoMusic 站内歌曲。主仓库不下载 Apple Music 音频。管理员需先配置并启用官方 Apple Music API。

## 歌单来源

公开分享链接使用 `url`（例如 https://music.apple.com/us/playlist/example/pl.example）；也可使用 `playlistId` 和 `storefront`（例如 us）。个人歌单使用 `libraryPlaylistId`，并提供 Apple 用户授权令牌。三种来源互斥。所有请求均须登录 NekoMusic，使用 `Authorization: Bearer <NekoMusic token>`；个人资料库请求额外使用 `Music-User-Token` 请求头。Apple 授权须由用户在与服务端开发者身份兼容的 MusicKit 应用取得，不能使用 Apple ID 密码替代。

### GET /loser/applemusic/library

返回用户已授权且 Apple API 可见的个人歌单：
```json
{"success":true,"message":"ok","data":{"playlists":[{"id":"p.example","name":"Favorite Songs"}]}}
```
收藏歌曲歌单仅在 Apple API 实际返回时可选择；不会依据名称推测其身份。若未返回，可先在 Apple Music 创建普通歌单并加入要迁移的曲目。

### GET /loser/applemusic/getSongListDetail

查询参数为上述一种歌单来源。响应示例：
```json
{"success":true,"message":"ok","data":{"id":"pl.example","name":"My playlist","tracks":[{"id":"123","title":"Song","artist":"Artist","album":"Album","durationMs":180000}],"skipped":0}}
```
`skipped` 表示无法作为歌曲导入的条目数量。

### POST /loser/applemusic/pull

使用 `application/x-www-form-urlencoded`，包含上述一种歌单来源及目标 `targetPlaylistId`（已有且属于当前用户的歌单）或 `targetPlaylistName`（新歌单），两种目标互斥。支持与其他来源一致的 SSE 事件：`start`、`track`、`progress`、`done`、`error`。曲目状态沿用现有导入协议；客户端依据 `playlistAdded` 统计实际新增曲目。未命中默认报告失败；仅管理员明确启用且独立 Fetch 插件支持该来源时，才可能由插件处理。客户端不应直接调用或依赖下载实现。

普通请求错误返回 `{"success":false,"message":"..."}`。常见状态包括 400（参数无效）、401（未登录）、403（无权操作目标歌单）、429（繁忙）、502（上游请求失败）、503（服务未配置）。导入开始后的异常通过 SSE error 事件返回。

## 官方资料

- [Apple Music API](https://developer.apple.com/documentation/applemusicapi)
- [Generating Developer Tokens](https://developer.apple.com/documentation/applemusicapi/generating-developer-tokens)
