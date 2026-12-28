const phrases = {
  next: ['下一步', '下1步', '下步', '继续下一步', '下一个步骤', 'next', 'next step'],
  prev: ['上一步', '上1步', '上步', '回到上一步', '前一步', 'back', 'previous', 'previous step', 'go back'],
  repeat: [
    '再来一遍',
    '再读一遍',
    '再读1遍',
    '再说一遍',
    '再听一遍',
    '重复',
    '重复这一步',
    '重读',
    '重听',
    '读这一步',
    '朗读这一步',
    'repeat',
    'repeat step',
    'read again',
    'say that again',
  ],
  ingredients: [
    '用料',
    '读用料',
    '本步用料',
    '读本步用料',
    '读材料',
    '需要什么材料',
    '需要哪些材料',
    'ingredients',
    'read ingredients',
    'step ingredients',
  ],
  all: ['全部用料', '读全部用料', '所有用料', '全部材料', '读全部材料', 'all ingredients', 'read all ingredients'],
  audio: ['播放原声', '播放语音', '播放录音', '播放讲解', '听原声', 'play recording', 'play audio', 'play voice note'],
  video: ['播放视频', '看视频', 'play video'],
  start: ['开始计时', '开始倒计时', '计时', 'start timer', 'start the timer'],
  pause: ['暂停计时', '暂停倒计时', 'pause timer', 'pause the timer'],
  resume: ['恢复计时', '继续计时', '继续倒计时', 'resume timer', 'resume the timer'],
  cancel: ['取消计时', '取消倒计时', '停止计时', 'stop timer', 'cancel timer', 'cancel the timer'],
  time: ['还剩多久', '还要多久', '还有多久', '还剩多少时间', '剩余时间', 'time left', 'how much time is left', 'how much time left'],
  ack: ['知道了', '收到', 'got it', 'dismiss timer'],
  read: ['开启朗读', '继续朗读', '开始朗读', '朗读步骤', 'start reading', 'resume reading', 'read aloud'],
  mute: ['关闭朗读', '暂停朗读', '停止朗读', 'stop reading', 'pause reading'],
  micOff: [
    '关闭语音',
    '关闭麦克风',
    '关闭语音控制',
    '停止监听',
    'turn off mic',
    'turn off microphone',
    'stop listening',
    'turn off voice control',
  ],
  help: ['语音帮助', '口令帮助', '有哪些口令', '怎么说', 'voice help', 'help', 'commands'],
}
const actions = new Map(Object.entries(phrases).flatMap(([key, words]) => words.map((word) => [word, key])))
const englishNumbers =
  'zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty'.split(
    ' ',
  )
const tens = 'zero ten twenty thirty forty fifty sixty seventy eighty ninety'.split(' ')

function count(text) {
  if (/^[0-9]{1,5}$/.test(text)) return Number(text)
  if (/^(?:[一二两三四五六七八九]|[一二三四五六七八九]?十[一二三四五六七八九]?)$/.test(text)) {
    const digit = (s) => '零一二三四五六七八九'.indexOf(s.replace('两', '二'))
    const [high, low] = text.split('十')
    return low === undefined ? digit(high) : (digit(high) || 1) * 10 + digit(low)
  }
  if (englishNumbers.includes(text)) return englishNumbers.indexOf(text)
  if (!/^[a-z]+(?:[ -][a-z]+)?$/.test(text)) return 0
  const [high, low] = text.split(/[ -]/)
  const units = low ? englishNumbers.indexOf(low) : 0
  if (tens.indexOf(high) >= 2 && (low ? units > 0 && units < 10 : true)) return tens.indexOf(high) * 10 + units
  return 0
}

// 只解析最终结果的一整句。保留否定词和小数点，避免把“不要下一步”“计时 1.5 分钟”误当成口令。
function recipeQuestion(text) {
  function ask(kind, value = '') {
    return { action: 'ask', kind, value }
  }
  if (!/[一-龥]/.test(text)) {
    if (/^(?:what(?:'s| is) next|what (?:do i|should i) do next|how do i do the next step)$/.test(text)) return ask('preview')
    const when = /^when (?:do i|should i|to) (?:add|use) (?:the )?([a-z][a-z -]{0,40})$/.exec(text)
    if (when) return ask('when', when[1] === 'it' ? '' : when[1])
    const amount =
      /^how (?:much|many)(?: (?:of )?(?:the )?([a-z][a-z -]{0,40}?))?(?: (?:do i|should i) (?:need|use|add))?(?: (in total|for this step))?$/.exec(
        text,
      )
    if (amount) return ask(amount[2] === 'in total' ? 'total' : amount[2] ? 'current' : 'amount', amount[1] === 'it' ? '' : amount[1])
    return null
  }
  const body = text.replace(/^(?:请问|问一下|告诉我|问)?(?:那|那么)?(?:刚才说的|刚才说|刚才|刚刚说)?/, '').replace(/(?:呢|啊|呀|来着)$/, '')
  if (/^(?:(?:下一步|下1步|接下来|然后)(?:该|要)?(?:怎么做|做什么|干什么|怎么办|怎么弄)|后面怎么做)$/.test(body)) return ask('preview')
  const total = /一共|总共|总量|整道菜/
  const current = /这一步|这步|本步|现在/
  const kind = total.test(body) ? 'total' : current.test(body) ? 'current' : 'amount'
  const words = body.replace(total, '').replace(current, '')
  if (/^(?:它)?(?:什么时候|第几步|哪一步)(?:放|加|用)$/.test(words)) return ask('when')
  if (/^(?:它)?(?:要|应该)?(?:放|用|加)?多少$/.test(words)) return ask(kind)
  const timing =
    /^(?:([一-龥a-zA-Z0-9]{1,16}?)(?:要|应该|是)?(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下锅|下|用)|(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下)([一-龥a-zA-Z0-9]{1,16}))$/.exec(
      words,
    )
  const result =
    timing ||
    /^(?:([一-龥a-zA-Z0-9]{1,16}?)(?:的用量是|的用量|需要|应该|要|得|该|用)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)|(?:需要|应该|要|得|该)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)([一-龥a-zA-Z0-9]{1,16}))$/.exec(
      words,
    )
  return result ? ask(timing ? 'when' : kind, result[1] || result[2]) : null
}

export function cookCommand(transcript) {
  if (!transcript || transcript.length > 80) return null
  let text = transcript
    .toLowerCase()
    .replace(/[０-９]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
    .trim()
    .replace(/^[。.！!？?；;]+|[。.！!？?；;]+$/g, '')
  if (/[0-9][\s,，、､]+[0-9]/.test(text)) return null
  if (/[一-龥]/.test(text)) {
    text = text
      .replace(/[\s，,、]/g, '')
      .replace(/^(?:请|麻烦)?(?:帮我|给我)?/, '')
      .replace(/吧$/, '')
  } else {
    text = text.replace(/[,\s]+/g, ' ').replace(/^please | please$/g, '')
  }
  const prompt = text.replace(/^问|(?:呢|呀|啊)$/g, '')
  if (
    /^(?:哪(?:个|道|些)菜(?:快好|快到时间|该处理|好|到时间)了?|(?:现在)?(?:有哪些菜在计时|所有计时|查看计时|几个菜在计时)|which dish is (?:ready|next|almost ready)|list timers|show timers)$/.test(
      prompt,
    )
  )
    return { action: 'dishes' }
  if (
    /^(?:(?:我)?(?:刚才|刚刚|现在|目前)?(?:我)?(?:已经)?(?:做到|到|做到了|到了)(?:哪|哪儿|哪里|哪步|哪一步|第几步)(?:了|啦)?|(?:我)?(?:现在|目前)(?:是|在)?(?:第几步|哪一步)(?:了)?|(?:当前|现在的|刚才的)?进度(?:怎么样了)?)$/.test(
      prompt,
    ) ||
    /^(?:where was i|where am i|what step am i on|where did i leave off)$/.test(prompt)
  )
    return { action: 'progress' }
  if (
    /^(?:(?:下一步|下1步|接下来)(?:要|该|需要|得)?(?:提前)?(?:准备|备好|用)(?:什么|哪些)(?:食材|材料|用料)?)$/.test(prompt) ||
    /^what (?:should i|do i|do i need to) prepare next$/.test(prompt)
  )
    return { action: 'prepare' }
  const action = actions.get(text)
  if (action) return { action }
  const question = recipeQuestion(text)
  if (question) return question
  const step = /^(?:跳到|回到|转到|读)?第(.+)步$/.exec(text) || /^(?:go to |read )?step (.+)$/.exec(text)
  if (step) {
    const value = count(step[1])
    return value > 0 ? { action: 'step', value } : null
  }
  if (/^(?:开始)?(?:计时|倒计时)半分钟$/.test(text) || /^(?:set |start )?(?:a )?timer for half a minute$/.test(text)) {
    return { action: 'start', value: 30 }
  }
  const mixed =
    /^(?:开始)?(?:计时|倒计时)(.+?)分钟?(?:半|(.+?)秒钟?)$/.exec(text) ||
    /^(?:set |start )?(?:a )?timer for (.+?) minutes? (?:and a half|(?:and )?(.+?) seconds?)$/.exec(text)
  if (mixed) {
    const minutes = mixed[1] === 'a' && text.includes('minute') ? 1 : count(mixed[1])
    const seconds = mixed[2] ? count(mixed[2]) : 30
    if (minutes < 1 || minutes >= 1440 || seconds < 1 || seconds >= 60) return null
    return { action: 'start', value: minutes * 60 + seconds }
  }
  const timer =
    /^(?:开始)?(?:计时|倒计时)(.+?)(分钟|秒钟|秒)$/.exec(text) ||
    /^(?:(?:set |start )?(?:a )?timer (?:for )?)(.+?) (minutes?|seconds?)$/.exec(text) ||
    /^(?:set |start )?(?:a )?(.+?)[ -](minutes?|seconds?) timer$/.exec(text)
  if (!timer) return null
  const value = count(timer[1]) * (/^(分钟|minute)/.test(timer[2]) ? 60 : 1)
  return value > 0 && value <= 86399 ? { action: 'start', value } : null
}

export function cookingPrompts(t, english) {
  const voice = (key, vars = {}) => t('kitchen.guide.voice.' + key, vars)
  function duration(seconds) {
    const parts = [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    return ['hour', 'minute', 'second']
      .map((unit, i) => (parts[i] || (!seconds && i === 2) ? t('kitchen.guide.voice.' + unit, { n: parts[i] }, parts[i]) : ''))
      .filter(Boolean)
      .join(english ? ' ' : '')
  }
  function food(items, all) {
    if (!items.length) return voice('empty')
    const names = items.map(({ name, quantity, unit }) => [name, quantity, unit].filter(Boolean).join(english ? ' ' : ''))
    return voice(all ? 'allFood' : 'stepFood', { items: names.join(english ? ', ' : '，') })
  }
  function step(item, index, total) {
    const parts = [voice('progress', { n: index + 1, total })]
    if (item.heat) {
      const name = t('kitchen.guide.' + item.heat)
      parts.push(item.heat === 'OFF' ? name : voice('heat', { name }))
    }
    if (item.ingredients.length) parts.push(food(item.ingredients, false))
    if (item.content.trim()) parts.push(item.content.trim().replace(/[。.]+$/, ''))
    if (item.timer_seconds) parts.push(voice('suggested', { time: duration(item.timer_seconds) }))
    if (!item.content.trim()) {
      if (item.audio_url) parts.push(voice('audio'))
      else if (item.video_url) parts.push(voice('video'))
      else if (item.image_url) parts.push(voice('photo'))
    }
    return parts.join(english ? '. ' : '。')
  }
  // 口令按当前状态执行，避免“开始”重置前一步的计时或“暂停”反而启动它。
  function timer({ action, value }, suggested, owner, left, running) {
    const n = owner + 1
    const time = duration(left)
    if (action === 'ack' && owner >= 0 && !left) return { message: voice('dismissed'), change: 'cancel' }
    if (action === 'cancel' && owner >= 0) return { message: voice('canceled'), change: 'cancel' }
    if (owner < 0) {
      if (action !== 'start') return { message: voice('none') }
      const seconds = value || suggested
      if (!seconds) return { message: voice('needTime') }
      return { message: voice('started', { time: duration(seconds) }), change: 'start', seconds }
    }
    if (!left) return { message: voice('done', { n }) }
    if (action === 'pause' && running) return { message: voice('paused', { time }), change: 'pause' }
    if (action === 'resume' && !running) return { message: voice('resumed', { time }), change: 'resume' }
    return { message: voice(running ? 'left' : 'waiting', { n, time }) }
  }
  // 问答只返回朗读文本，预读不能切换步骤、播放媒体或改动计时。
  function answer({ kind, value }, steps, index, all, previous = '') {
    if (kind === 'preview') return { reply: steps[index + 1] ? step(steps[index + 1], index + 1, steps.length) : voice('last') }
    const query = value || previous
    if (!query) return { reply: voice('whichIngredient') }
    const matches = (item) => item.name.trim().toLowerCase() === query.toLowerCase()
    const uses = steps.flatMap((item, i) => (item.ingredients.some(matches) ? [i] : []))
    const totals = all.filter(matches)
    const name = (totals[0] || steps[uses[0]]?.ingredients.find(matches))?.name
    if (!name) return { reply: voice('unknownIngredient') }
    const join = english ? ', ' : '，'
    const hasAmount = (item) => String(item.quantity ?? '').trim() !== ''
    const amount = (items) =>
      items
        .filter(matches)
        .map((item) => (hasAmount(item) ? [item.quantity, item.unit].join(english ? ' ' : '').trim() : voice('unspecified')))
        .join(join)
    const numbers = (indices) => indices.map((i) => voice('stepNumber', { n: i + 1 })).join(english ? ', ' : '、')
    if (kind === 'when') {
      if (uses.length) return { name, reply: voice('usedIn', { name, steps: numbers(uses) }) }
      const mentioned = steps.flatMap((item, i) => (item.content.toLowerCase().includes(name.toLowerCase()) ? [i] : []))
      return { name, reply: mentioned.length ? voice('mentionedIn', { name, steps: numbers(mentioned) }) : voice('noTiming', { name }) }
    }
    const items = steps[index].ingredients.filter(matches)
    if (kind !== 'total' && items.some(hasAmount)) return { name, reply: voice('currentAmount', { name, amount: amount(items) }) }
    const total = totals.some(hasAmount) ? voice('totalAmount', { name, amount: amount(totals) }) : ''
    if (kind === 'total' || (kind !== 'current' && !uses.length)) return { name, reply: total || voice('missingTotal', { name }) }
    if (kind === 'current' || items.length)
      return { name, reply: [voice('missingCurrent', { name }), total].filter(Boolean).join(english ? '. ' : '。') }
    return {
      name,
      reply: total || [name, ...uses.map((i) => [voice('stepNumber', { n: i + 1 }), amount(steps[i].ingredients)].join(join))].join(join),
    }
  }
  function preparation(next) {
    const items = next?.ingredients.filter((item) => item.name.trim()) ?? []
    if (!items.length) return ''
    const list = items
      .slice(0, 3)
      .map(({ name, quantity, unit }) => (quantity ? [name, quantity, unit].filter(Boolean).join(english ? ' ' : '') : name))
      .join(english ? ', ' : '、')
    return items.length > 3 ? voice('prepareList', { list, n: items.length }) : list
  }
  function progress(steps, index, owner, left, running) {
    const current = steps[index]
    const detail = step(index === owner ? { ...current, timer_seconds: 0 } : current, index, steps.length)
    if (owner < 0) return detail
    return [timer({ action: 'time' }, 0, owner, left, running).message, detail].join(english ? '. ' : '。')
  }
  return { voice, step, food, timer, duration, answer, preparation, progress }
}
