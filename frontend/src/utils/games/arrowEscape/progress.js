import { saveStorage, memberSavePrefix } from '../saveFile'

// 只记已经到达的关数。模式、棋子和撤回记录属于本次游玩。
function keyFor(member, mode) {
  return memberSavePrefix(member) + 'arrow-escape:' + mode + ':v1'
}
export function readLevel(member, mode, storage = saveStorage()) {
  if (member == null || !storage) return 1
  try {
    const n = Number(storage.getItem(keyFor(member, mode)))
    return Number.isSafeInteger(n) && n >= 1 ? n : 1
  } catch {
    return 1
  }
}
export function storeLevel(member, mode, level, storage = saveStorage()) {
  if (member == null || !storage || !Number.isSafeInteger(level) || level < 1) return false
  try {
    // 另一个标签页可能已经过了更多关。
    const highest = Math.max(level, readLevel(member, mode, storage))
    storage.setItem(keyFor(member, mode), String(highest))
    return true
  } catch {
    return false
  }
}
