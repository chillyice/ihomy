import { saveStorage, memberSavePrefix } from '../saveFile'

// 旧档为纯关号。通关时将关号和该模式累计毛线一次写入，避免重复领奖。
function keyFor(member, mode) {
  return memberSavePrefix(member) + 'arrow-escape:' + mode + ':v1'
}
function readProgress(member, mode, storage = saveStorage()) {
  const empty = { level: 1, yarn: 0 }
  if (member == null || !storage) return empty
  try {
    const data = JSON.parse(storage.getItem(keyFor(member, mode)))
    const level = data?.level ?? data
    const yarn = data?.yarn
    return Number.isSafeInteger(level) && level >= 1 ? { level, yarn: Number.isSafeInteger(yarn) && yarn > 0 ? yarn : 0 } : empty
  } catch {
    return empty
  }
}
export function readLevel(member, mode, storage) {
  return readProgress(member, mode, storage).level
}
export function readYarn(member, storage) {
  return readProgress(member, 'flat', storage).yarn + readProgress(member, 'cube', storage).yarn
}
export function completeLevel(member, mode, level, count, storage = saveStorage()) {
  const gained = readLevel(member, mode, storage) > level ? 0 : count
  const total = readYarn(member, storage) + gained
  return { gained, total, saved: storeLevel(member, mode, level + 1, storage, gained) }
}
export function storeLevel(member, mode, level, storage = saveStorage(), gained = 0) {
  if (member == null || !storage || !Number.isSafeInteger(level) || level < 1) return false
  try {
    // 另一个标签页可能已经过了更多关。
    const prev = readProgress(member, mode, storage)
    if (prev.level >= level) return true
    const yarn = prev.yarn + gained
    storage.setItem(keyFor(member, mode), yarn ? JSON.stringify({ level, yarn }) : String(level))
    return true
  } catch {
    return false
  }
}
