import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import { battleStatus, useRecentBattle, vitalBars } from './currentWorkBattle'

const campaign = { hp: 36, maxHp: 120, mp: 0, maxMp: 60, seq: 2 }
const battle = { name: '山道', times: 3, done: 1, battle: true, nextAt: 5500 }
const t = (key, values) => [key.split('.').at(-1), values]

describe('工作栏的战况', () => {
  it('首战前只随战斗队头显示，战后保留到主动关闭，下场结算再打开', () => {
    const snapshot = ref({ ...campaign, seq: 0 })
    const pending = ref(null)
    const { recentBattle, dismissBattle } = useRecentBattle(snapshot, pending)
    expect(recentBattle.value).toBeNull()
    pending.value = battle
    expect(recentBattle.value).toBe(snapshot.value)
    snapshot.value = campaign
    pending.value = null
    expect(recentBattle.value).toBe(snapshot.value)
    dismissBattle()
    expect(recentBattle.value).toBeNull()
    snapshot.value = { ...campaign, hp: 90 }
    expect(recentBattle.value).toBeNull()
    snapshot.value = { ...campaign, seq: 3 }
    expect(recentBattle.value).toBe(snapshot.value)
  })

  it('无场次编号的旧存档用最近战报恢复，未加载上限时不显示空条', () => {
    const snapshot = ref({ reports: [{ at: 100 }] })
    const { recentBattle } = useRecentBattle(snapshot, ref(null))
    expect(recentBattle.value).toBeNull()
    snapshot.value.maxHp = 120
    expect(recentBattle.value).toBe(snapshot.value)
  })

  it('法力为零不显示满蓝，换装后不超过上限，旧存档无蓝量上限时只显示生命', () => {
    expect(vitalBars(campaign, 3000)).toEqual([
      { code: 'HP', value: 36, max: 120 },
      { code: 'MP', value: 0, max: 60 },
    ])
    expect(vitalBars({ ...campaign, mp: 90 }, 3000)[1].value).toBe(60)
    expect(vitalBars({ ...campaign, maxMp: null }, 3000)).toHaveLength(1)
  })

  it('休养中优先显示复活倒计时，到点只取服务端预告的生命值', () => {
    const resting = { ...campaign, hp: 0, reviveAt: 4800, reviveHp: 55 }
    expect(vitalBars(resting, 3000)[0].value).toBe(0)
    expect(battleStatus(battle, resting, 3000, t)).toEqual({
      progress: ['battleProgress', { done: 1, n: 3 }],
      wait: ['revive', { s: 2 }],
    })
    expect(vitalBars(resting, 4800)[0].value).toBe(55)
    expect(battleStatus(battle, resting, 4800, t).wait).toEqual(['nextIn', { s: 1 }])
    expect(resting.hp).toBe(0)
  })

  it('不限场次仍显示已打场次，到时不再显示等待信息', () => {
    expect(battleStatus({ ...battle, times: 0 }, campaign, 5500, t)).toEqual({
      progress: ['battleProgress', { done: 1, n: '∞' }],
      wait: '',
    })
  })
})
