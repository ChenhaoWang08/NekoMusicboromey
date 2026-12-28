import { test } from 'node:test'
import assert from 'node:assert/strict'
import { BlobWriter, ZipWriter, BlobReader } from '@zip.js/zip.js'
import { readAppleFiles, parseSongText } from '../src/utils/appleLibrary.js'

const tracksName = 'Apple Music Library Tracks.json'
const listsName = 'Apple Music Library Playlists.json'
const tracks = '[{"Track Identifier":987654321012345671,"Title":"一","Artist":"A","Email":"private"},' +
  '{"Track Identifier":987654321012345672,"Title":"二","Artist":"B","Playlist Only Track":true}]'
const playlists = '[{"Container Type":"Playlist","Title":"我的歌单","Playlist Item Identifiers":[987654321012345672,9,987654321012345671]}]'

async function zip(entries) {
  const writer = new ZipWriter(new BlobWriter(), { useWebWorkers: false })
  for (const [name, content] of Object.entries(entries)) {
    await writer.add(name, new BlobReader(new Blob([content])))
  }
  return writer.close()
}

test('Apple 原始嵌套 ZIP 在本地解析，区分歌单独有歌曲，保留大整数和歌曲顺序', async () => {
  const data = await zip({
    ['Apple_Media_Services/Apple Music Activity/' + tracksName + '.zip']: await zip({ [tracksName]: tracks }),
    ['Apple_Media_Services/Apple Music Activity/' + listsName + '.zip']: await zip({ [listsName]: playlists }),
    'other.json': 'ignore'
  })
  const original = await zip({ 'Apple Media Services information/Apple_Media_Services.zip': data })
  const result = await readAppleFiles([new File([original], 'Apple Media Services information.zip')])
  assert.deepEqual(result, [
    { name: '资料库全部歌曲', tracks: [{ title: '一', artist: 'A' }], skipped: 0 },
    { name: '我的歌单', tracks: [{ title: '二', artist: 'B' }, { title: '一', artist: 'A' }], skipped: 1 }
  ])
})

test('分开选择 JSON，丢失曲库或错误格式会给出明确提示', async () => {
  const files = [new File([playlists], listsName), new File([tracks], tracksName)]
  assert.equal((await readAppleFiles(files)).length, 2)
  await assert.rejects(readAppleFiles(files.slice(0, 1)), /缺少/)
  await assert.rejects(readAppleFiles([new File(['not json'], tracksName)]), /无效/)
  await assert.rejects(readAppleFiles([new File(['bad'], 'a.zip')]), /ZIP/)
})

test('可识别粘贴清单、iTunes TSV 和大歌单，统计缺失项', () => {
  const [list] = parseSongText('名称\t艺人\t专辑\r\n歌曲 A\t歌手甲\t专辑\n无歌手\n歌曲 B - 歌手乙')
  assert.equal(list.skipped, 1)
  assert.deepEqual(list.tracks, [{ title: '歌曲 A', artist: '歌手甲' }, { title: '歌曲 B', artist: '歌手乙' }])
  assert.equal(parseSongText('歌 - 甲\n'.repeat(3501))[0].tracks.length, 3501)
  assert.throws(() => parseSongText('xxx'), /未识别/)
})
