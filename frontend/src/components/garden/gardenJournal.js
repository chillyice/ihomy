// Only list venues with a tending screen. A shared bed is operable for every family member.
export function summarizeGarden(plots) {
  const accessible = plots.filter((p) => p.mine === true && (p.venue === 'WINDOWSILL' || (p.venue === 'BACKYARD' && p.ownerUid === '')))
  const firstPot = accessible.find((p) => p.venue === 'WINDOWSILL' && p.slotNo === 0)
  const growing = accessible.filter((p) => p.cropCode)
  const groups = [
    { key: 'harvest', plots: growing.filter((p) => p.harvestable) },
    { key: 'water', plots: growing.filter((p) => !p.harvestable && p.thirsty) },
  ].filter((group) => group.plots.length)
  return { firstPot, growingCount: growing.length, groups }
}
