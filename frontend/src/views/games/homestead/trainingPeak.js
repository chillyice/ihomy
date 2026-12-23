// 两张原画各自标定器具脚底中心与最大宽度（占画幅的百分比）。
export const trainingPlots = {
  RANGED: [14.3, 40.5, 11.3],
  ATTACK: [41.2, 34.8, 10.6],
  SPIRIT: [65.8, 28.8, 7.5],
  MAGIC: [77.6, 49.8, 18.3],
  MELEE: [21.9, 78.2, 14.4],
  VITALITY: [46.2, 63, 11.5],
  QI: [71.6, 76.8, 16.3],
}
export const portraitPlots = {
  RANGED: [26, 28, 27],
  ATTACK: [72.5, 28, 23],
  SPIRIT: [15, 46.4, 21],
  MAGIC: [48.5, 48.5, 32.5],
  MELEE: [84, 47, 24],
  VITALITY: [25, 66.1, 27],
  QI: [66, 66, 34],
}
export const isTraining = (code) => Object.hasOwn(trainingPlots, code)

// 只压低铺在地面上的圆盘与坐台，保留竖直器具的原比例。
export function practiceDepth(code, level) {
  if (code === 'MAGIC') return level >= 7 ? 0.61 : 0.51
  return code === 'QI' ? 0.8 : 1
}

// 场地对照图放大器具所处的地面，保留实际的台阶、石座和木板。
export function practiceBackdrop(code) {
  const [x, y, width] = trainingPlots[code]
  const zoom = 42 / width
  const position = (from, to) => (from * zoom - to) / (zoom - 1) + '%'
  return { backgroundSize: zoom * 100 + '% auto', backgroundPosition: position(x, 50) + ' ' + position(y, 95) }
}
