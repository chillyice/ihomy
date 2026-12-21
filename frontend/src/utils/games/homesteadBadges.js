import { apprenticeProjection } from './homesteadApprentice'

/** 任务点每攒满 50 可领一份瓦舍福袋 */
export const QUEST_GIFT_POINTS = 50

/**
 * 主导航红点:按页面/技能码汇总「可领取/可收取」的数量。
 * 只读取 /state 已有字段,不额外发请求;返回 { [code]: count },count > 0 才写入。
 */
export function homesteadBadges({ questInfo, questSlots, apprentice, actions, nowMs, weekly, discoveries, contentActions }) {
  const badges = {}
  const claimable = (questSlots || []).filter((row) => row.claimable).length
  const gift = Number(questInfo?.points) >= QUEST_GIFT_POINTS ? 1 : 0
  if (claimable + gift > 0) badges.QUEST = claimable + gift
  if (questInfo?.visitor && !questInfo.visitor.claimed) badges.YARD = 1
  const weeklyReady = (weekly?.rows || []).filter(
    (row) => !row.claimed && Number(row.target) > 0 && Number(row.progress) >= Number(row.target),
  ).length
  if (weeklyReady > 0) badges.WEEKLY = weeklyReady
  const apprenticeReady = (apprentice?.rows || []).filter(
    (row) => row.hired && apprenticeProjection(row, actions?.[row.action], apprentice?.keepBp, nowMs).ready,
  ).length
  if (apprenticeReady > 0) badges.APPRENTICE = apprenticeReady
  const skillByKey = new Map()
  for (const action of contentActions || []) {
    for (const drop of action.discoveries || []) {
      if (drop.key && action.skill && !skillByKey.has(drop.key)) skillByKey.set(drop.key, action.skill)
    }
  }
  for (const row of discoveries || []) {
    const count = Number(row.available) || 0
    const skill = skillByKey.get(row.key)
    if (skill && count > 0) badges[skill] = (badges[skill] || 0) + count
  }
  return badges
}
