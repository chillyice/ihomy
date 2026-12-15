// 只用永久进度记里程，今日余舱、航次、灯数只影响推荐，不让已完成的目标跨日倒退。
export function buildRiverPath(river, inventory = {}) {
  const { quay, voyage, water, wharves, stamps, collected, tickets, pages } = river
  const { places, total, fair } = quay
  const [first, ...further] = voyage.routes
  const openPorts = wharves.filter((port) => port.limit > 0)
  const unfinished = voyage.pages.filter((page) => !page.unlocked)
  const missing = (cost) => {
    const item = Object.keys(cost).find((code) => (inventory[code] || 0) < cost[code])
    return item && { item, count: cost[item] - (inventory[item] || 0) }
  }
  const goals = [
    { id: 'meet', phase: 'start', done: total > 0 },
    { id: 'sail', phase: 'start', done: first.finished > 0, route: first },
    { id: 'light', phase: 'start', done: water.clears > 0 || water.best >= 0 },
    { id: 'stamp', phase: 'start', done: collected.length > 0 },
    { id: 'port', phase: 'expand', done: openPorts.length > 0 },
    ...further.map((route) => ({ id: 'explore', phase: 'expand', done: route.finished > 0, route })),
    { id: 'fair', phase: 'expand', done: fair.claimed },
    { id: 'journal', phase: 'master', done: !unfinished.length },
    { id: 'collection', phase: 'master', done: collected.length === stamps.length },
  ]
  const done = goals.filter((goal) => goal.done).length
  const result = (goal, action) => ({ goals, done, goal, ...action })
  const repair = (goal, candidates, extra) => {
    const site = candidates.find((row) => !missing(row.stages[row.level].cost)) || candidates[0]
    return result(goal, { tab: 'quay', action: 'repair', site, missing: missing(site.stages[site.level].cost), ...extra })
  }
  const voyageTo = (goal, route) => result(goal, { tab: 'voyage', action: 'depart', route, missing: missing(route.cost) })

  if (voyage.trip) {
    const route = voyage.routes.find((row) => row.code === voyage.trip.route)
    const goal = goals.find((row) => row.route === route && !row.done) || goals.find((row) => row.id === 'journal' && !row.done)
    return result(goal, { action: 'resume', tab: 'voyage', route, trip: voyage.trip })
  }

  // 有现成物料的铺子优先。都缺料时，优先工序较早的铺面。
  const sites = places.filter((site) => site.level < site.stages.length).sort((a, b) => a.level - b.level)
  const available = stamps.filter((seal) => !collected.includes(seal.skill) && seal.pages <= pages)
  const stamp = available.find((seal) => places.some((row) => row.skill === seal.skill && row.level))
  const canLight = water.best < water.lights.length
  const lanterns = (goal, seal) => {
    // 同 RiverWaterway 的展示口径，只提示目标灯数，实际奖励仍由服务端结算。
    const needed = seal ? seal.price - tickets : Infinity
    const target = water.best < 0 ? Math.max(1, Math.ceil((needed - 3) / 2)) : water.best + Math.ceil(needed / 2)
    return result(goal, { tab: 'water', action: 'light', stamp: seal, lights: Math.min(water.lights.length, target) })
  }
  const space = openPorts.filter((port) => port.sent < port.limit)
  const freight = () => {
    const stocked = space.flatMap((port) => port.cargo.filter((row) => inventory[row.item] >= row.size).map((cargo) => ({ port, cargo })))
    const best = stocked.find((row) => row.cargo.wanted) || stocked[0]
    const port = best?.port || space[0]
    const cargo = best?.cargo || port.cargo.find((row) => row.wanted) || port.cargo[0]
    return { tab: 'cargo', action: 'ship', site: port, cargo, missing: missing({ [cargo.item]: cargo.size }) }
  }
  for (const goal of goals) {
    if (goal.done) continue
    const { id, route } = goal
    if (id === 'meet') return repair(goal, sites)
    if (id === 'port')
      return repair(
        goal,
        sites.filter((row) => row.level === sites.at(-1).level),
      )
    if (route) {
      if (total < route.required) return repair(goal, sites, { route })
      if (voyage.remaining > 0) return voyageTo(goal, route)
    }
    if (id === 'light') return lanterns(goal, stamp?.price > tickets ? stamp : undefined)
    if (id === 'stamp' || id === 'collection') {
      if (!stamp) {
        const site = sites.find((row) => row.skill === available[0]?.skill)
        if (site) return repair(goal, [site], { stamp: available[0] })
        continue
      }
      if (tickets >= stamp.price) return result(goal, { action: 'unlock', tab: 'stamps', stamp })
      if (canLight) return lanterns(goal, stamp)
      if (space.length) return result(goal, { ...freight(), stamp })
    }
    if (id === 'fair') {
      if (sites.length) return repair(goal, sites)
      return result(goal, { action: 'fair', tab: 'quay' })
    }
    if (id === 'journal' && voyage.remaining > 0) {
      const routes = voyage.routes.filter((row) => unfinished.some((page) => page.route === row.code))
      return voyageTo(goal, routes.find((row) => !missing(row.cost)) || routes[0])
    }
  }
  if (done < goals.length) return result(null, { action: 'rest' })
  if (canLight) return lanterns(null)
  if (space.length) return result(null, freight())
  return result(null, { action: 'switch', tab: 'stamps' })
}
