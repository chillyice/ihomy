import { bpToPercent } from './homestead'
import { projectedHp } from './homesteadBattle'

export function matchesMeal(buff, skill, kind) {
  const target = buff?.target
  if (target === 'WORKSHOP') return kind === 'PROCESS' || kind === 'REFINE'
  return !target || target === 'ALL' || target === skill || target === kind
}

// 食盒、水囊只放大从行囊取出的这一份。已生效的 buff.bp 是服务端实际值，不能再乘一次。
export function carriedMeal(buff, bonusBp) {
  if (!buff || !(bonusBp > 0)) return buff
  return { ...buff, bp: Math.floor((buff.bp * (10000 + Number(bonusBp))) / 10000) }
}

export function mealDescription(buff, t, targetLabel, active = false, carryable = true) {
  if (!buff) return ''
  const { kind, target, minutes: m } = buff
  const p = bpToPercent(kind === 'GATHER_PROCESS' ? Math.min(1500, buff.bp) : buff.bp)
  const range = targetLabel(target)
  if (kind === 'WEAR_GUARD') {
    return active ? t('games.homestead.meal.wear', { p }) : t('games.homestead.wearGuardText', { p, m })
  }
  if (kind === 'RARE_GUARANTEE') {
    return active
      ? range + ' · ' + t('games.homestead.buffKind.RARE_GUARANTEE')
      : t('games.homestead.rareGuaranteeText', { target: range, m })
  }
  const text = (key) => t('games.homestead.meal.' + key, { p, target: range, n: buff.bp, haste: bpToPercent(Math.min(1000, buff.bp * 10)) })
  if (kind === 'HEAL' && !carryable) return text('manualAid')
  if (kind === 'HEAL' || kind === 'RESTORE_MP') return text(kind) + ' · ' + text('auto')
  let effect
  if (['GATHER_PROCESS', 'REGEN_HP', 'REGEN_MP'].includes(kind)) effect = text(kind)
  else if (kind === 'EFFICIENCY' && target === 'WORKSHOP') effect = text('efficiency')
  else effect = range + ' · ' + t('games.homestead.buffKind.' + kind) + ' +' + p + '%'
  return active ? effect : t('games.homestead.meal.serving', { effect, m })
}

// 手动急救只报可用状态，实际回复量取 consume.healed。倒计时跨过复活时刻时沿用战斗页的气血。
export function firstAid(campaign, now) {
  if (campaign?.reviveAt > now) return { block: 'rest', wait: campaign.reviveAt - now }
  const hp = projectedHp(campaign, now)
  if (campaign?.maxHp && hp >= campaign.maxHp) return { block: 'full' }
  if (campaign?.healReadyAt > now) return { block: 'cooldown', wait: campaign.healReadyAt - now }
  return { hp, maxHp: campaign?.maxHp }
}

// 副产物每次自然读条只判一次。仅显示服务端给出的实际概率，不并入保底产量、效率或多收。
export function gatheringExtra(preview) {
  const bonus = preview?.gatherBonus
  if (!bonus?.item || !(bonus.chancePpm > 0)) return null
  return { item: bonus.item, qty: bonus.qty, percent: bonus.chancePpm / 10000 }
}
