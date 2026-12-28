import assert from 'node:assert/strict'
import { test } from 'node:test'
import { parsePlaylistSource, playlistSourceFields } from '../src/utils/playlistImport.js'

test('各渠道保留数字歌单 ID 的精度', () => {
  for (const source of Object.keys(playlistSourceFields)) {
    assert.equal(parsePlaylistSource(source, ' 7434476168507637799 '), '7434476168507637799')
  }
})

test('网易云和 QQ 从分享文案、网页及移动端链接提取歌单 ID', () => {
  for (const [source, text] of [
    ['netease', '分享歌单 https://music.163.com/#/playlist?id=123&userid=456'],
    ['netease', 'https://music.163.com/m/playlist?creatorId=456&id=123'],
    ['netease', 'https://music.163.com/playlist/123/456'],
    ['qq', 'https://y.qq.com/n/ryqq/playlist/123'],
    ['qq', 'https://y.qq.com/n/yqq/playsquare/123.html'],
    ['qq', '分享 https://i.y.qq.com/n2/m/share/details/taoge.html?id=123&foo=456。'],
    ['qq', 'https://y.qq.com/portal/playlist.html?disstid=123'],
  ]) assert.equal(parsePlaylistSource(source, text), '123', text)
})

test('酷狗和汽水保留短链、查询参数及酷狗全局 ID', () => {
  for (const [source, link] of [
    ['kugou', 'https://t1.kugou.com/1hXk7bdG7V3'],
    ['kugou', 'https://m.kugou.com/songlist/gcid_123abc/'],
    ['qishui', 'https://music.douyin.com/qishui/share/playlist?playlist_id=7434476168507637799&foo=1'],
    ['qishui', 'https://qishui.douyin.com/s/iQJQNPDh/'],
  ]) assert.equal(parsePlaylistSource(source, '分享歌单 ' + link + ' 打开应用'), link)
  assert.equal(parsePlaylistSource('kugou', 'collection_3_12345678_1_0'), 'collection_3_12345678_1_0')
})

test('拒绝错误平台、非歌单 ID、超出接口限制的输入', () => {
  for (const [source, text] of [
    ['netease', 'https://music.163.com/song?id=123'],
    ['netease', '9223372036854775808'],
    ['qq', 'https://music.163.com/playlist?id=123'],
    ['qq', 'https://y.qq.com/n/ryqq/playlist/123abc'],
    ['qq', '1'.repeat(20)],
    ['kugou', 'https://t1.kugou.com/' + 'a'.repeat(235)],
    ['qishui', 'https://qishui.com.example.org/playlist/123'],
    ['qishui', 'https://qishui.douyin.com/' + 'a'.repeat(2048)],
    ['unknown', '123'],
  ]) assert.equal(parsePlaylistSource(source, text), '', text)
})
