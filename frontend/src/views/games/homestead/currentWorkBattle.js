import { computed, ref } from 'vue'
import { projectedHp } from '@/utils/games/homesteadBattle'

// 只折叠本次战况。切页、重新对账和工作收货不会重置，下一场结算后自动显示。
export function useRecentBattle(campaign, pendingBattle) {
  const dismissed = ref(null)
  const last = computed(() => campaign.value.seq || campaign.value.reports?.[0]?.at || campaign.value.reviveAt)
  const recentBattle = computed(() =>
    campaign.value.maxHp > 0 && (pendingBattle.value || (last.value && last.value !== dismissed.value)) ? campaign.value : null,
  )
  function dismissBattle() {
    dismissed.value = last.value
  }
  return { recentBattle, dismissBattle }
}

export function vitalBars(campaign, now) {
  const values = [{ code: 'HP', value: projectedHp(campaign, now), max: campaign.maxHp }]
  if (campaign.maxMp > 0) {
    const mp = Math.max(0, Math.min(campaign.maxMp, campaign.mp ?? campaign.maxMp))
    values.push({ code: 'MP', value: mp, max: campaign.maxMp })
  }
  return values
}

export function battleStatus(row, campaign, now, t) {
  const progress = row
    ? t('games.homestead.queue.battleProgress', { done: row.done, n: row.times || '∞' })
    : t('games.homestead.battle.tabs.field') + ' ↗'
  const seconds = (until) => Math.ceil(((until || 0) - now) / 1000)
  const rest = seconds(campaign?.reviveAt)
  const next = seconds(row?.nextAt)
  let wait = ''
  if (rest > 0) wait = t('games.homestead.arena.revive', { s: rest })
  else if (next > 0) wait = t('games.homestead.arena.nextIn', { s: next })
  return { progress, wait }
}
