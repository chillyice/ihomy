import { useI18n } from 'vue-i18n'

const messages = {
  'zh-CN': {
    styles: { GALE: '追风连击', BULWARK: '磐阵回锋', EMBER: '叠火鸣印', TIDE: '听潮回春' },
    effects: { GALE: '追击', BULWARK: '格挡反伤', EMBER: '引爆', TIDE: '回春' },
    mechanics: [
      '盗铃',
      '顶笋',
      '听风',
      '千叶幕',
      '余烬',
      '釉壳',
      '炉压',
      '换相',
      '沫灯',
      '开合',
      '回桨',
      '涨潮',
      '噬刻',
      '衔星',
      '漏沙',
      '逆辰',
    ],
    links: '搭配 {n}/4',
    count: '{name} ×{n}',
    foe: '敌方变招',
    sealed: '信物压制 · {name}',
    meal: '食盒',
    scout: '探路笔记',
    inactive: '搭配不足 2 项',
  },
  en: {
    styles: { GALE: 'Gale Rush', BULWARK: 'Stone Reprisal', EMBER: 'Ember Seals', TIDE: 'Renewing Tide' },
    effects: { GALE: 'Follow-up', BULWARK: 'Counter', EMBER: 'Detonation', TIDE: 'Recovery' },
    mechanics: [
      'Bell theft',
      'Bamboo ram',
      'Wind sense',
      'Leaf veil',
      'Cinders',
      'Glaze',
      'Furnace',
      'Shifting masks',
      'Foam lights',
      'Clamshell',
      'Backstroke',
      'High tide',
      'Time eater',
      'Star thief',
      'Falling sand',
      'Rewind',
    ],
    links: '{n}/4 matched',
    count: '{name} ×{n}',
    foe: 'Enemy effects',
    sealed: 'Sealed · {name}',
    meal: 'Meal',
    scout: 'Scout notes',
    inactive: 'Needs 2 matches',
  },
}

/** 回放只读取服务端触发位和总数。截短的日志以整波结算为准。 */
export function useWildBattle() {
  const { t } = useI18n({ useScope: 'local', messages })
  const count = (name, n) => t('count', { name, n })
  function describe(wave) {
    const data = wave?.wild
    if (!data || !Object.hasOwn(messages.en.styles, data.style)) return null
    const code = [wave.monster, wave.code, wave.foes?.[0]?.code].find((s) => /^WILD_([0-9]|1[0-5])$/.test(s))
    if (!code) return null
    const id = Number(code.slice(5))
    const effect = t('effects.' + data.style)
    const mechanic = t('mechanics[' + id + ']')
    return {
      id,
      code,
      style: t('styles.' + data.style),
      links: t('links', { n: data.links }),
      supplies: [data.meal && t('meal'), data.scout && t('scout')].filter(Boolean).join(' · '),
      effect,
      mechanic,
      player: data.links < 2 ? t('inactive') : count(effect, data.styleTriggers),
      enemy: data.ward ? t('sealed', { name: mechanic }) : count(mechanic, data.enemyTriggers),
      pulse: (index) => {
        const mask = data.pulses?.[index] || 0
        return [mask & 2 && effect, mask & 1 && mechanic].filter(Boolean).join(' · ')
      },
    }
  }
  function summary(waves) {
    const first = describe(waves[0])
    if (!first) return ''
    const total = (key) => waves.reduce((sum, row) => sum + (Number(row.wild?.[key]) || 0), 0)
    return [first.style, count(first.effect, total('styleTriggers')), count(t('foe'), total('enemyTriggers'))].join(' · ')
  }
  return { describe, summary }
}
