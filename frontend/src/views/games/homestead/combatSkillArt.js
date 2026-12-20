import routes from '@/assets/games/homestead/combat-routes.svg'
import commonHunt from '@/assets/games/homestead/combat-common-hunt.webp'
import meleeWard from '@/assets/games/homestead/combat-melee-ward.webp'
import spiritPassive from '@/assets/games/homestead/combat-spirit-passive.webp'

export const combatSkillArt = new Map()

function registerSheet(sheet, rows) {
  rows.forEach((row, y) => {
    row.forEach((code, x) => {
      combatSkillArt.set(code, { backgroundImage: `url('${sheet}')`, backgroundPosition: `${(x * 100) / 3}% ${(y * 100) / 3}%` })
    })
  })
}

registerSheet(commonHunt, [
  ['COMMON_STRIKE', 'COMMON_GALE', 'COMMON_FURY', 'COMMON_BULWARK'],
  ['COMMON_HEAL', 'COMMON_FOCUS', 'COMMON_CLEANSE', 'HUNT_AIM'],
  ['HUNT_PIERCE', 'HUNT_POISON', 'HUNT_SNARE', 'HUNT_MARK'],
  ['HUNT_HOUND', 'HUNT_RAIN', 'HUNT_KING'],
])

registerSheet(meleeWard, [
  ['MELEE_CLEAVE', 'MELEE_RUPTURE', 'MELEE_BLEED', 'MELEE_TRIP'],
  ['MELEE_TAUNT', 'MELEE_BLADE', 'MELEE_WHIRL', 'MELEE_EXECUTE'],
  ['WARD_BASH', 'WARD_VIGIL', 'WARD_RIPOSTE', 'WARD_BLIND'],
  ['WARD_LANTERN', 'WARD_ORDERS', 'WARD_SWEEP', 'WARD_BASTION'],
])

registerSheet(spiritPassive, [
  ['WARD_SILENCE', 'EXORCISE_TALISMAN', 'EXORCISE_FIRE', 'EXORCISE_CALM'],
  ['EXORCISE_BURN', 'EXORCISE_THUNDER', 'EXORCISE_BREATH', 'EXORCISE_PURGE'],
  ['EXORCISE_EDICT', 'EXORCISE_STUN', 'PASSIVE_IRONBODY', 'PASSIVE_KEEN'],
  ['PASSIVE_SWIFT', 'PASSIVE_CRUEL', 'PASSIVE_BLOOD'],
])

registerSheet(routes, [
  ['MELEE_NEEDLE', 'MELEE_CRESCENT', 'WARD_RAMPART', 'MELEE_QUAKE'],
  ['HUNT_LONGBOW', 'HUNT_VOLLEY', 'HUNT_RICOCHET', 'EXORCISE_GOLD'],
  ['EXORCISE_BLOOM', 'EXORCISE_TIDE', 'EXORCISE_FLARE', 'EXORCISE_ROCK'],
])
