// 数量只改变预览和提交的组数。配方、单组经验和满级前可用经验取自服务器。
export function wildRefinePlan(recipe, inventory, requested, xp) {
  const valid = Number.isInteger(requested) && requested >= 1 && requested <= 99
  const quantity = valid ? requested : 1
  const scale = (items) => Object.fromEntries(Object.entries(items).map(([code, n]) => [code, n * quantity]))
  const max = Math.min(99, ...Object.entries(recipe.cost).map(([code, n]) => Math.floor((inventory[code] || 0) / n)))
  return {
    quantity,
    valid,
    max,
    ready: valid && quantity <= max,
    cost: scale(recipe.cost),
    reward: scale(recipe.reward),
    xp: xp && valid ? Math.min(xp.limit, xp.unit * quantity) : 0,
  }
}

export function trekBlueprintRate(leg, charts) {
  const missing = charts.some((entry) => !entry.learned && leg.patterns?.includes(entry.code))
  return missing && leg.patternPpm ? leg.patternPpm / 10000 : 0
}
