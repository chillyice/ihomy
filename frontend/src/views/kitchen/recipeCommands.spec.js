import { describe, expect, it } from 'vitest'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/kitchenGuide/zh-CN'
import en from '@/i18n/kitchenGuide/en'
import { cookCommand, cookingPrompts } from './recipeCommands'
import { recipeStep } from './recipeSteps'

function prompts(english = false) {
  const { t } = createI18n({
    legacy: false,
    locale: english ? 'en' : 'zh-CN',
    messages: { 'zh-CN': { kitchen: { guide: zh } }, en: { kitchen: { guide: en } } },
  }).global
  return cookingPrompts(t, english)
}

describe('hands-free cooking', () => {
  it('recaps the selected step and identifies the original timer without suggesting another timer', () => {
    for (const text of [
      '我刚才做到哪一步了',
      '刚才我做到哪了',
      '做到哪儿了',
      '现在第几步了',
      '我做到哪里了',
      'Where was I?',
      'What step am I on?',
    ])
      expect(cookCommand(text), text).toEqual({ action: 'progress' })
    for (const text of ['下一步准备什么', '接下来要准备哪些食材', 'What should I prepare next?'])
      expect(cookCommand(text)).toEqual({ action: 'prepare' })
    expect(cookCommand('不用告诉我做到哪了')).toBeNull()
    const steps = [
      { content: '煮开', ingredients: [], timer_seconds: 90 },
      {
        content: '放入鸡蛋',
        ingredients: [
          { name: '鸡蛋', quantity: '2', unit: '个' },
          { name: '葱花', quantity: '少许' },
        ],
      },
    ]
    const { progress, preparation } = prompts()
    expect(preparation(steps[1])).toBe('鸡蛋2个、葱花少许')
    expect(preparation(steps[0])).toBe('')
    expect(preparation(undefined)).toBe('')
    expect(preparation({ ingredients: Array(5).fill({ name: '盐', quantity: '1', unit: '克' }) })).toBe('盐1克、盐1克、盐1克等5种食材')
    const recap = progress(steps, 1, 0, 25, false)
    expect(recap).toContain('第1步计时已暂停，还剩25秒')
    expect(recap).toContain('第2步，共2步')
    expect(recap).toContain('放入鸡蛋')
    expect(progress(steps, 0, 0, 28, true)).not.toContain('建议计时')
    expect(progress(steps, 0, 0, 0, false)).toContain('时间到')
    expect(progress(steps, 0, -1, 0, false)).toContain('建议计时')
    expect(steps[0].timer_seconds).toBe(90)
  })
  it('distinguishes a question from navigation and only quotes the recipe', () => {
    const salt = { name: '盐', quantity: '1', unit: '克' }
    const items = [
      { ...salt, quantity: '2' },
      { name: '鸡蛋', quantity: '3', unit: '个' },
      { name: '油', quantity: '', unit: '' },
    ]
    const steps = [
      { content: '拌匀', ingredients: [salt] },
      { content: '放入鸡蛋', ingredients: [salt] },
    ]
    const { answer } = prompts()
    let last
    function ask(text, index = 0) {
      const command = cookCommand(text)
      expect(command?.action, text).toBe('ask')
      const result = answer(command, steps, index, items, last)
      last = result.name
      return result.reply
    }
    expect(ask('刚才说放多少盐？')).toBe('本步用盐1克')
    expect(ask('那一共用多少呢')).toBe('整道菜用盐2克')
    expect(ask('那什么时候放')).toBe('盐，第1步、第2步用到')
    expect(ask('鸡蛋什么时候放')).toBe('鸡蛋在第2步的文字里提到')
    expect(ask('需要几个鸡蛋')).toBe('整道菜用鸡蛋3个')
    expect(ask('这一步加多少鸡蛋')).toBe('本步没写鸡蛋的用量。整道菜用鸡蛋3个')
    expect(ask('油放多少')).toContain('没写')
    expect(ask('糖放多少')).toContain('没有找到')
    expect(ask('那放多少')).toContain('食材名')
    expect(ask('下一步怎么做')).toContain('放入鸡蛋')
    expect(ask('接下来做什么', 1)).toBe('已经是最后一步')
    expect(cookCommand('下一步')).toEqual({ action: 'next' })
    expect(cookCommand('还剩多少时间')).toEqual({ action: 'time' })
    expect(cookCommand('盐放多少')).toEqual(cookCommand('请问放多少盐'))
    expect(cookCommand('鸡蛋什么时候放')).toEqual(cookCommand('什么时候放鸡蛋'))
  })
  it('answers English recipe questions with the right scope', () => {
    const { answer } = prompts(true)
    const ingredients = [{ name: 'Salt', quantity: '2', unit: 'g' }]
    const steps = [{ ingredients, content: 'Stir.' }]
    expect(answer(cookCommand('How much salt do I need?'), steps, 0, ingredients).reply).toContain('2 g')
    expect(answer(cookCommand('When do I add the salt?'), steps, 0, ingredients).reply).toContain('step 1')
    expect(cookCommand('What do I do next?').kind).toBe('preview')
    expect(cookCommand('How much salt in total?')).toEqual({ action: 'ask', kind: 'total', value: 'salt' })
  })
  it('only accepts one complete command, including Chinese, numbers and English', () => {
    const expected = {
      '请，帮我 下一步！': 'next',
      '回到上一步。': 'prev',
      再说一遍吧: 'repeat',
      读用料: 'ingredients',
      全部用料: 'all',
      播放原声: 'audio',
      播放视频: 'video',
      语音帮助: 'help',
      开始计时: 'start',
      暂停计时: 'pause',
      继续计时: 'resume',
      取消计时: 'cancel',
      '还剩多久？': 'time',
      知道了: 'ack',
      停止朗读: 'mute',
      继续朗读: 'read',
      关闭语音: 'micOff',
      'Please, next step.': 'next',
      Ingredients: 'ingredients',
      'Time left?': 'time',
      'Turn off mic': 'micOff',
    }
    for (const [phrase, action] of Object.entries(expected)) expect(cookCommand(phrase), phrase).toEqual({ action })
    for (const phrase of [
      '不要下一步',
      '下一步再放盐',
      '下一步上一步',
      '不用取消计时',
      '关闭',
      '第零步',
      '第几步',
      '第十十步',
      '计时0秒',
      '计时1.5分钟',
      '计时1,5分钟',
      '计时1， 5分钟',
      '计时 １ ５ 分钟',
      '第1、 5步',
      '计时一分六十秒',
      '计时零分半',
      '计时半秒',
      '计时1440分半',
      '计时1440分钟',
      '计时一秒后取消',
      '计时999999999秒',
      '暂停',
      'skip to next step',
      'do not cancel timer',
      'start timer for -3 minutes',
      'please stop',
    ]) {
      expect(cookCommand(phrase), phrase).toBeNull()
    }
    expect(cookCommand('跳到第二十三步')).toEqual({ action: 'step', value: 23 })
    expect(cookCommand('第８步')).toEqual({ action: 'step', value: 8 })
    expect(cookCommand('go to step twenty-three')).toEqual({ action: 'step', value: 23 })
    expect(cookCommand('计时两分钟')).toEqual({ action: 'start', value: 120 })
    expect(cookCommand('开始计时十分钟')).toEqual({ action: 'start', value: 600 })
    expect(cookCommand('计时半分钟')).toEqual({ action: 'start', value: 30 })
    expect(cookCommand('倒计时一分半')).toEqual({ action: 'start', value: 90 })
    expect(cookCommand('计时两分三十秒')).toEqual({ action: 'start', value: 150 })
    expect(cookCommand('开始计时 3 分钟 15 秒钟')).toEqual({ action: 'start', value: 195 })
    expect(cookCommand('计时1439分59秒')).toEqual({ action: 'start', value: 86399 })
    expect(cookCommand('Set a timer for a minute and a half')).toEqual({ action: 'start', value: 90 })
    expect(cookCommand('timer for two minutes and thirty seconds')).toEqual({ action: 'start', value: 150 })
    expect(cookCommand('timer for half a minute')).toEqual({ action: 'start', value: 30 })
    expect(cookCommand('倒计时６５０秒钟')).toEqual({ action: 'start', value: 650 })
    expect(cookCommand('timer for three minutes')).toEqual({ action: 'start', value: 180 })
    expect(cookCommand('Set a 2 minute timer')).toEqual({ action: 'start', value: 120 })
  })

  it('keeps the examples shown in the help panel actionable in both languages', () => {
    expect(Object.keys(en.voice).sort()).toEqual(Object.keys(zh.voice).sort())
    for (const dict of [zh.voice, en.voice]) {
      for (const key of ['nav', 'food', 'play', 'timing', 'timerActions', 'modes']) {
        for (const phrase of dict[key].split(/\u3000| · /)) expect(cookCommand(phrase), phrase).toBeTruthy()
      }
    }
  })

  it('speaks the step with heat, local amounts and duration without reading media URLs', () => {
    const { step, food, duration } = prompts()
    const item = recipeStep({
      content: '翻炒。',
      heat: 'LOW',
      timer_seconds: 3705,
      audio_url: '/private/audio.m4a',
      ingredients: [{ name: '盐', quantity: 2, unit: '克' }],
    })
    expect(step(item, 1, 4)).toBe('第2步，共4步。小火。本步用料，盐2克。翻炒。建议计时1小时1分钟45秒')
    expect(food([{ name: '盐', quantity: '8', unit: '克' }], true)).toBe('全部用料，盐8克')
    expect(step(recipeStep({ audio_url: '/files/record' }), 0, 1)).toContain('请听原声')
    expect(step(recipeStep({ video_url: '/files/video' }), 0, 1)).toContain('请看步骤视频')
    expect(step(recipeStep({ image_url: '/files/photo' }), 0, 1)).toContain('请看步骤图片')
    expect(duration(0)).toBe('0秒')
    expect(prompts(true).duration(3721)).toBe('1 hour 2 minutes 1 second')
    expect(prompts(true).step(recipeStep({ heat: 'OFF' }), 1, 2)).toBe('Step 2 of 2. Heat off')
  })

  it('never overwrites a timer from a previous step or toggles a repeated action', () => {
    const { timer } = prompts()
    const act = (phrase, owner = 0, left = 61, running = true) => timer(cookCommand(phrase), 22, owner, left, running)
    expect(act('开始计时', -1, 0, false).seconds).toBe(22)
    expect(act('计时三分钟', -1, 0, false).seconds).toBe(180)
    expect(act('开始计时').change).toBeUndefined()
    expect(act('计时三分钟')).toEqual({ message: '第1步计时还剩1分钟1秒' })
    expect(act('暂停计时').change).toBe('pause')
    expect(act('暂停计时', 0, 61, false).change).toBeUndefined()
    expect(act('继续计时', 0, 61, false).change).toBe('resume')
    expect(act('继续计时').change).toBeUndefined()
    expect(act('知道了').change).toBeUndefined()
    expect(act('知道了', 2, 0, false).change).toBe('cancel')
    expect(act('还剩多久', 2, 0, false)).toEqual({ message: '第3步时间到' })
    expect(act('取消计时').change).toBe('cancel')
  })
})
