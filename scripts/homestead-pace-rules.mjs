// 仅读取服务端工期档位。旧报表仍能按 JSON 里的原工时对照历史版本。
import { readFileSync } from 'node:fs'
import { LEVELS } from './homestead-gear-content.mjs'

const source = new URL('../backend/src/main/java/com/ihomy/homestead/core/HomesteadPace.java', import.meta.url)
const java = readFileSync(source, 'utf8')
const declaration = java.match(/\bPERCENT\s*=\s*List\.of\(([\d,\s]+)\)/)
const thresholds = [...LEVELS, 120, 140]
export const pacePercents = Object.freeze(declaration?.[1].split(',').map(Number) ?? [])
if (pacePercents.length !== thresholds.length || pacePercents.some((n) => !Number.isInteger(n) || n < 100)) {
  throw new Error('无法核对 HomesteadPace.PERCENT，请同步工期报表')
}

export function workSeconds(seconds, level) {
  const index = thresholds.findLastIndex((start) => level >= start)
  if (index < 0 || !Number.isSafeInteger(seconds) || seconds < 1) throw new RangeError('无效的工期或等级')
  return Math.ceil((seconds * pacePercents[index]) / 100)
}
