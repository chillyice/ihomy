import { slotFamily } from '@/utils/games/homestead'

// 从背包、穿戴位点进来时固定实例。图鉴只有蓝本码，多件同名时由玩家明确选定。
export function inspectionFor(input, pieces) {
  const { code, id, slot = '', links = false, bag } = typeof input === 'string' ? { code: input } : input
  const matches = id == null ? pieces.filter((row) => row.code === code) : []
  return { code, id: id ?? (matches.length === 1 ? matches[0].id : null), slot, links, bag, choose: matches.length > 1 }
}

export function trialSlotsFor(piece, slots) {
  if (!piece || piece.wornSlot || piece.pending || piece.reservedForMerge || piece.bagTiers || piece.unique) return []
  return slots
    .filter(
      (tile) =>
        slotFamily(tile.code) === piece.family &&
        !tile.reserved &&
        (tile.code !== 'OFF_HAND' || (!piece.twoHanded && !piece.offBlocked)) &&
        (tile.code !== 'WEAPON' || !piece.mainBlocked),
    )
    .map((tile) => tile.code)
}

export function wearRequirement(piece, t, te) {
  const reasons = []
  if (piece.reservedForMerge) reasons.push(t('games.homestead.remake.reserved'))
  if (piece.bandOk === false) {
    const key = 'games.homestead.workshop.gearBand.T' + piece.band
    reasons.push(t('games.homestead.workshop.bandGate', { n: piece.band, name: te(key) ? t(key) : '' }))
  }
  if (piece.levelOk === false) reasons.push(t('games.homestead.compareGear.level', { skill: piece.needSkill, n: piece.needLevel }))
  if (piece.mainBlocked) reasons.push(t('games.homestead.compareGear.blockedMain'))
  return reasons.join(' · ')
}
