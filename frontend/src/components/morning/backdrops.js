const assets = import.meta.glob('../../assets/morning/*-{day,night}{,-alt}.webp', { eager: true, import: 'default', query: '?url' })
const lastByScene = new Map()

function backdropOptions(condition, night) {
  const stem = '../../assets/morning/' + condition + (night ? '-night' : '-day')
  return [assets[stem + '.webp'], assets[stem + '-alt.webp']]
}

export function weatherBackdrop(condition, night) {
  return backdropOptions(condition, night)[0] ?? ''
}

// 昼夜与天气分别抽取,同一组合打开两次时换一张。只记本次浏览会话。
export function pickMorningBackdrop(condition, night) {
  const options = backdropOptions(condition, night).filter(Boolean)
  if (!options.length) return ''
  const previous = lastByScene.get(options[0])
  const choices = options.length > 1 ? options.filter((url) => url !== previous) : options
  const next = choices[Math.floor(Math.random() * choices.length)]
  lastByScene.set(options[0], next)
  return next
}

const vistas = import.meta.glob('../../assets/morning/vistas/*.webp', { eager: true, import: 'default', query: '?url' })
const lastVista = new Map()

// 同一光照下只轮换天气相容的取景。当前实例的云、降水和光线仍独立变化。
export function pickVista(condition, night, hour) {
  let choices
  if (condition === 'snow') choices = [night ? 'city' : 'alpine']
  else if (condition === 'rain' || condition === 'thunder') choices = night ? ['canal'] : ['canal', 'tea']
  else if (condition === 'fog' || condition === 'overcast') choices = [night ? 'canal' : 'tea']
  else if (night) choices = ['beacon']
  else if (hour < 8 || hour >= 17) choices = ['coast']
  else choices = ['lake', 'rail']
  const previous = lastVista.get(condition)
  const candidates = choices.length > 1 ? choices.filter((name) => name !== previous) : choices
  const name = candidates[Math.floor(Math.random() * candidates.length)]
  lastVista.set(condition, name)
  return vistas['../../assets/morning/vistas/' + name + '.webp']
}
