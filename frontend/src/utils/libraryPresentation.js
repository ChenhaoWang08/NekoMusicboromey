// 仅基于当前授权范围内已加载的列表生成展示顺序，不改动原数组或导入目标。
export function visiblePlaylists(rows, filter, byName, language) {
  const normalize = value => String(value ?? '').normalize('NFKC').toLowerCase()
  const text = normalize(filter).trim()
  const result = rows.filter(row => !text || normalize(row.name).includes(text))
  return byName ? result.sort((a, b) => a.name.localeCompare(b.name, language)) : result
}

export function ownsPlaylist(user, playlist) {
  return Number.isSafeInteger(user?.id) && user.id > 0 && user.id === playlist?.userId
}

// 以位置区分同一曲目的多次出现，过滤受限曲目后重新计算起播下标。
export function playbackSelection(rows, position) {
  const selected = rows[position]
  if (!selected || selected.playable === false) return null
  const tracks = rows.filter(row => row.playable !== false)
  const index = rows.slice(0, position).filter(row => row.playable !== false).length
  return { tracks, index }
}
