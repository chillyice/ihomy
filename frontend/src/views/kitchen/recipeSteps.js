import { localFilePath } from '@/utils/assetUrl'

export const heatOptions = ['LOW', 'MEDIUM', 'HIGH', 'OFF']
export const mediaKeys = ['image_url', 'video_url', 'audio_url']

// JSON 列也可能来自早期客户端。保留未知字段，食材用量兼容数字和「适量」。
export function recipeRows(raw) {
  try {
    const rows = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(rows) ? rows.filter((x) => x && typeof x === 'object' && !Array.isArray(x)) : []
  } catch {
    return []
  }
}

export function asIngredient(item) {
  return { ...item, name: String(item.name ?? '').trim(), quantity: String(item.quantity ?? ''), unit: String(item.unit ?? '') }
}

export function recipeStep(item = {}) {
  const seconds = Number(item.timer_seconds)
  const step = {
    ...item,
    content: String(item.content ?? ''),
    heat: heatOptions.includes(item.heat) ? item.heat : '',
    timer_seconds: Number.isInteger(seconds) && seconds > 0 && seconds < 86400 ? seconds : 0,
    ingredients: recipeRows(item.ingredients)
      .map(asIngredient)
      .filter((row) => row.name),
  }
  for (const key of mediaKeys) {
    const url = typeof item[key] === 'string' ? item[key].trim() : ''
    step[key] = localFilePath(url) || url
  }
  return step
}

export function hasStep(step) {
  return Boolean(step.content.trim() || step.heat || step.timer_seconds || step.ingredients.length || mediaKeys.some((key) => step[key]))
}

export function savedSteps(steps) {
  return JSON.stringify(steps.map(recipeStep).filter(hasStep))
}

export function clockText(seconds) {
  const parts = [Math.floor(seconds / 60) % 60, seconds % 60]
  if (seconds >= 3600) parts.unshift(Math.floor(seconds / 3600))
  return parts.map((n) => String(n).padStart(2, '0')).join(':')
}

export function timeLeft(end, now) {
  return Math.max(0, Math.ceil((end - now) / 1000))
}
