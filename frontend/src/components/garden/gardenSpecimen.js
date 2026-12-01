// The first tile is bare soil. The other seven tiles are plant silhouettes.
const shapes = { ROSETTE: 4, FLOAT: 4, TRAP: 4, MAT: 4, BUSH: 5, TREE: 6, CLIMB: 7, HANGING: 7, CRAWL: 7, ERECT: 7 }
const stageSize = [0, 0.29, 0.58, 0.76, 0.89, 1]

export function plantStyle(plot) {
  const stage = Math.min(5, plot.stage)
  let tile = shapes[plot.form] ?? 5
  if (plot.cropCode === 'CATGRASS') tile = stage <= 3 ? 2 : 3
  else if (stage === 1) tile = 1
  return {
    '--sheet-x': `${((tile % 4) * 100) / 3}%`,
    '--sheet-y': tile < 4 ? '0%' : '100%',
    '--plant-scale': stageSize[stage],
  }
}
