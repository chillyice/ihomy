// 老黄历纯逻辑:农历(取自浏览器内置 Intl 中国历法)、四柱干支、建除十二神、黄黑道值神、
// 冲煞、纳音、彭祖百忌、宜忌与十二时辰吉凶。不依赖网络与第三方农历库。
// 干支与节气用常数表/朔望公式推算;宜忌据建除十二神传统歌诀,仅供传统文化参考。

export const MIN_DATE = '1900-01-01'
export const MAX_DATE = '2100-12-31'

const STEMS = ['甲', '乙', '丙', '丁', '戊', '己', '庚', '辛', '壬', '癸']
const BRANCHES = ['子', '丑', '寅', '卯', '辰', '巳', '午', '未', '申', '酉', '戌', '亥']
const ZODIAC = ['鼠', '牛', '虎', '兔', '龙', '蛇', '马', '羊', '猴', '鸡', '狗', '猪']

// 农历月:Intl 输出「十一月」等,展示统一用传统称呼
const LUNAR_MONTH_NAMES = {
  正月: 1,
  一月: 1,
  二月: 2,
  三月: 3,
  四月: 4,
  五月: 5,
  六月: 6,
  七月: 7,
  八月: 8,
  九月: 9,
  十月: 10,
  十一月: 11,
  冬月: 11,
  十二月: 12,
  腊月: 12,
}
const LUNAR_MONTH_TEXT = ['', '正月', '二月', '三月', '四月', '五月', '六月', '七月', '八月', '九月', '十月', '冬月', '腊月']
const LUNAR_DAY_DIGITS = ['', '一', '二', '三', '四', '五', '六', '七', '八', '九', '十']

// 二十四节气(从小寒起,索引 0/1 为 1 月,依此类推);偶数索引是「节」,用于划分节气月
const SOLAR_TERMS = [
  '小寒',
  '大寒',
  '立春',
  '雨水',
  '惊蛰',
  '春分',
  '清明',
  '谷雨',
  '立夏',
  '小满',
  '芒种',
  '夏至',
  '小暑',
  '大暑',
  '立秋',
  '处暑',
  '白露',
  '秋分',
  '寒露',
  '霜降',
  '立冬',
  '小雪',
  '大雪',
  '冬至',
]
const TERM_INFO = [
  0, 21208, 42467, 63836, 85337, 107014, 128867, 150921, 173149, 195551, 218072, 240693, 263343, 285989, 308563, 331033, 353350, 375494,
  397447, 419210, 440795, 462224, 483532, 504758,
]

const JIANCHU = ['建', '除', '满', '平', '定', '执', '破', '危', '成', '收', '开', '闭']
const JIANCHU_YIJI = [
  { yi: ['出行', '上任', '会友', '上书', '见工'], ji: ['动土', '开仓', '嫁娶', '安葬'] },
  { yi: ['除服', '疗病', '出行', '拆卸', '入宅'], ji: ['求官', '上任', '开张', '搬家', '探病'] },
  { yi: ['祈福', '祭祀', '结亲', '开市', '交易'], ji: ['服药', '求医', '栽种', '动土', '迁移'] },
  { yi: ['祭祀', '嫁娶', '修造', '动土', '涂泥'], ji: ['祈福', '求嗣', '赴任', '开市', '安葬'] },
  { yi: ['祭祀', '祈福', '嫁娶', '造屋', '装修', '修路', '开市', '入学', '上任', '入宅'], ji: ['诉讼', '出行', '交涉'] },
  { yi: ['祈福', '祭祀', '求子', '结婚', '立约'], ji: ['搬家', '远行'] },
  { yi: ['破屋', '坏垣', '求医', '治病'], ji: ['嫁娶', '开市', '交易', '安葬', '出行'] },
  { yi: ['祭祀', '祈福', '安床', '拆卸', '破土'], ji: ['登山', '乘船', '出行', '嫁娶', '造葬', '迁徙'] },
  {
    yi: ['结婚', '开市', '修造', '动土', '安床', '破土', '安葬', '搬迁', '交易', '求财', '出行', '立契', '竖柱', '栽种', '牧养'],
    ji: ['诉讼'],
  },
  { yi: ['祭祀', '求财', '签约', '嫁娶', '订盟'], ji: ['开市', '安床', '安葬', '入宅', '破土'] },
  { yi: ['疗病', '结婚', '交易', '入仓', '求职', '祭祀', '祈福', '开市', '出行', '求财', '手术', '修造'], ji: ['安葬'] },
  { yi: ['祭祀', '交易', '收敛', '埋穴', '造葬', '填坑', '补垣'], ji: ['开市', '出行', '求医', '手术', '嫁娶'] },
]

// 十二值神(黄道/黑道);索引 0/1/4/5/8/10 为黄道
const DAY_GODS = ['青龙', '明堂', '天刑', '朱雀', '金匮', '天德', '白虎', '玉堂', '天牢', '玄武', '司命', '勾陈']
const AUSPICIOUS_GOD_INDEXES = [0, 1, 4, 5, 7, 10]

// 六十甲子纳音(每两柱共用一名)
const NAYIN = [
  '海中金',
  '炉中火',
  '大林木',
  '路旁土',
  '剑锋金',
  '山头火',
  '涧下水',
  '城头土',
  '白蜡金',
  '杨柳木',
  '泉中水',
  '屋上土',
  '霹雳火',
  '松柏木',
  '长流水',
  '沙中金',
  '山下火',
  '平地木',
  '壁上土',
  '金箔金',
  '覆灯火',
  '天河水',
  '大驿土',
  '钗钏金',
  '桑柘木',
  '大溪水',
  '沙中土',
  '天上火',
  '石榴木',
  '大海水',
]

const PENGZU_STEM = [
  '甲不开仓财物耗散',
  '乙不栽植千株不长',
  '丙不修灶必见灾殃',
  '丁不剃头头必生疮',
  '戊不受田田主不祥',
  '己不破券二比并亡',
  '庚不经络织机虚张',
  '辛不合酱主人不尝',
  '壬不汲水更难提防',
  '癸不词讼理弱敌强',
]
const PENGZU_BRANCH = [
  '子不问卜自惹祸殃',
  '丑不冠带主不还乡',
  '寅不祭祀神鬼不尝',
  '卯不穿井水泉不香',
  '辰不哭泣必主重丧',
  '巳不远行财物伏藏',
  '午不苫盖屋主更张',
  '未不服药毒气入肠',
  '申不安床鬼祟入房',
  '酉不会客醉坐颠狂',
  '戌不吃犬作怪上床',
  '亥不嫁娶不利新郎',
]

// 十二时辰(子时跨零点)
const HOURS = [
  { branch: '子', label: '子时', range: '23:00-01:00' },
  { branch: '丑', label: '丑时', range: '01:00-03:00' },
  { branch: '寅', label: '寅时', range: '03:00-05:00' },
  { branch: '卯', label: '卯时', range: '05:00-07:00' },
  { branch: '辰', label: '辰时', range: '07:00-09:00' },
  { branch: '巳', label: '巳时', range: '09:00-11:00' },
  { branch: '午', label: '午时', range: '11:00-13:00' },
  { branch: '未', label: '未时', range: '13:00-15:00' },
  { branch: '申', label: '申时', range: '15:00-17:00' },
  { branch: '酉', label: '酉时', range: '17:00-19:00' },
  { branch: '戌', label: '戌时', range: '19:00-21:00' },
  { branch: '亥', label: '亥时', range: '21:00-23:00' },
]

// 农历固定节日(闰月不重复过节)
const LUNAR_FESTIVALS = {
  '1-1': '春节',
  '1-15': '元宵节',
  '2-2': '龙抬头',
  '5-5': '端午节',
  '7-7': '七夕',
  '7-15': '中元节',
  '8-15': '中秋节',
  '9-9': '重阳节',
  '12-8': '腊八节',
  '12-23': '小年',
}

// 公历固定节日(与后端 CalendarService 的 SOLAR_FESTIVALS 同口径)
const SOLAR_FESTIVALS = {
  '1-1': '元旦',
  '2-14': '情人节',
  '3-8': '妇女节',
  '3-12': '植树节',
  '4-1': '愚人节',
  '5-1': '劳动节',
  '5-4': '青年节',
  '6-1': '儿童节',
  '7-1': '建党节',
  '8-1': '建军节',
  '9-10': '教师节',
  '10-1': '国庆节',
  '12-24': '平安夜',
  '12-25': '圣诞节',
}

// 公历浮动节日:weekday 按 0=周日,nth 为当月第几个
const WEEKDAY_FESTIVALS = [
  { month: 5, weekday: 0, nth: 2, name: '母亲节' },
  { month: 6, weekday: 0, nth: 3, name: '父亲节' },
  { month: 11, weekday: 4, nth: 4, name: '感恩节' },
]

const lunarFormatter = new Intl.DateTimeFormat('zh-CN-u-ca-chinese', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: 'long',
  day: 'numeric',
})

const pad2 = (n) => String(n).padStart(2, '0')
const mod = (n, base) => ((n % base) + base) % base
const ymd = (y, m, d) => `${String(y).padStart(4, '0')}-${pad2(m)}-${pad2(d)}`

function parseYmd(dateStr) {
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dateStr || ''))
  if (!matched) throw new RangeError(`Invalid date: ${dateStr}`)
  const y = Number(matched[1])
  const m = Number(matched[2])
  const d = Number(matched[3])
  const probe = new Date(Date.UTC(y, m - 1, d))
  if (probe.getUTCFullYear() !== y || probe.getUTCMonth() + 1 !== m || probe.getUTCDate() !== d) {
    throw new RangeError(`Invalid date: ${dateStr}`)
  }
  return { y, m, d }
}

/** 日期加减天数(YYYY-MM-DD,按 UTC 运算避免本地时区跨日) */
export function shiftDate(dateStr, days) {
  const { y, m, d } = parseYmd(dateStr)
  const t = new Date(Date.UTC(y, m - 1, d) + days * 86_400_000)
  return ymd(t.getUTCFullYear(), t.getUTCMonth() + 1, t.getUTCDate())
}

/** 本机今天的 YYYY-MM-DD(不用 toISOString,那是 UTC) */
export function todayDate(now = new Date()) {
  return ymd(now.getFullYear(), now.getMonth() + 1, now.getDate())
}

/** 把日期夹在支持范围内(1900-01-01 ~ 2100-12-31) */
export function clampDate(dateStr) {
  if (String(dateStr) < MIN_DATE) return MIN_DATE
  if (String(dateStr) > MAX_DATE) return MAX_DATE
  return String(dateStr)
}

/** 地址栏允许单个有效公历日期。无效、重复或超出可查范围时由页面回到今天。 */
export function isAlmanacDate(value) {
  if (typeof value !== 'string' || value < MIN_DATE || value > MAX_DATE) return false
  try {
    parseYmd(value)
    return true
  } catch {
    return false
  }
}

/** 本地钟表小时对应的时辰。子时覆盖 23 点和次日 0 点。 */
export function almanacHourIndex(hour) {
  return Math.floor((hour + 1) / 2) % 12
}

/** 公历日期与星期文案(按 locale 输出,UTC 正午避免跨日) */
export function formatSolarDate(dateStr, locale = 'zh-CN') {
  const { y, m, d } = parseYmd(dateStr)
  const date = new Date(Date.UTC(y, m - 1, d, 12))
  const tag = String(locale).startsWith('en') ? 'en-US' : 'zh-CN'
  const dateText = new Intl.DateTimeFormat(tag, {
    timeZone: 'UTC',
    year: 'numeric',
    month: 'long',
    day: 'numeric',
  }).format(date)
  const weekdayText = new Intl.DateTimeFormat(tag, { timeZone: 'UTC', weekday: 'long' }).format(date)
  return { date: dateText, weekday: weekdayText }
}

/** 节气日期(经典世纪常数公式,返回公历年月日) */
export function solarTermDate(year, index) {
  const ms = 31_556_925_974.7 * (year - 1900) + TERM_INFO[index] * 60_000 + Date.UTC(1900, 0, 6, 2, 5)
  const month = Math.floor(index / 2) + 1
  const day = new Date(ms).getUTCDate()
  return { name: SOLAR_TERMS[index], year, month, day, num: year * 10000 + month * 100 + day, date: ymd(year, month, day) }
}

function lunarOf({ y, m, d }) {
  const parts = lunarFormatter.formatToParts(new Date(Date.UTC(y, m - 1, d, 4)))
  let year = 0
  let yearGanZhi = ''
  let monthRaw = ''
  let day = 0
  for (const part of parts) {
    if (part.type === 'relatedYear') year = Number(part.value)
    else if (part.type === 'yearName') yearGanZhi = part.value
    else if (part.type === 'month') monthRaw = part.value
    else if (part.type === 'day') day = Number(part.value)
  }
  const leap = monthRaw.startsWith('闰')
  const baseMonth = leap ? monthRaw.slice(1) : monthRaw
  const month = LUNAR_MONTH_NAMES[baseMonth]
  if (!year || !month || !day) throw new RangeError(`Unsupported lunar date: ${ymd(y, m, d)}`)
  const monthText = (leap ? '闰' : '') + LUNAR_MONTH_TEXT[month]
  const branchChar = yearGanZhi.slice(-1)
  return {
    year,
    yearGanZhi,
    month,
    day,
    leap,
    monthText,
    dayText: lunarDayText(day),
    text: monthText + lunarDayText(day),
    fullText: yearGanZhi + '年' + monthText + lunarDayText(day),
    zodiac: ZODIAC[BRANCHES.indexOf(branchChar)],
  }
}

function lunarDayText(day) {
  if (day <= 10) return '初' + LUNAR_DAY_DIGITS[day]
  if (day < 20) return '十' + LUNAR_DAY_DIGITS[day - 10]
  if (day === 20) return '二十'
  if (day < 30) return '廿' + LUNAR_DAY_DIGITS[day - 20]
  return '三十'
}

function dayCycleIndex(y, m, d) {
  // 已知 2000-01-07 为甲子日;JDN + 49 的经典换算
  const days = Math.floor(Date.UTC(y, m - 1, d) / 86_400_000)
  return mod(days + 2_440_588 + 49, 60)
}

/** 节气月(以「节」为界):返回当月起始节气与月支索引 */
function solarMonthOf(y, m, d) {
  const num = y * 10000 + m * 100 + d
  let best = null
  for (const year of [y - 1, y]) {
    for (let i = 0; i < 24; i += 2) {
      const term = solarTermDate(year, i)
      if (term.num <= num && (!best || term.num > best.num)) {
        best = { ...term, branch: (i / 2 + 1) % 12 }
      }
    }
  }
  return best
}

function buildHours(dayStem, dayBranch) {
  const godStart = mod((dayBranch - 2) * 2, 12)
  return HOURS.map((hour, index) => {
    const stem = ((dayStem % 5) * 2 + index) % 10
    const godIndex = mod(index - godStart, 12)
    return {
      branch: hour.branch,
      label: hour.label,
      range: hour.range,
      ganZhi: STEMS[stem] + BRANCHES[index],
      god: DAY_GODS[godIndex],
      lucky: AUSPICIOUS_GOD_INDEXES.includes(godIndex),
    }
  })
}

/**
 * 计算某天的老黄历信息。
 * @param {string} dateStr YYYY-MM-DD(1900-01-01 ~ 2100-12-31)
 */
export function buildAlmanac(dateStr) {
  const { y, m, d } = parseYmd(dateStr)
  if (dateStr < MIN_DATE || dateStr > MAX_DATE) throw new RangeError(`Date out of range: ${dateStr}`)
  const date = ymd(y, m, d)
  const num = y * 10000 + m * 100 + d

  const lunar = lunarOf({ y, m, d })
  const monthTerm = solarMonthOf(y, m, d)
  const monthBranch = monthTerm.branch

  // 四柱:年柱以立春为界,月柱以节气月为界
  const lichun = solarTermDate(y, 2)
  const pillarYear = num >= lichun.num ? y : y - 1
  const yearCycle = mod(pillarYear - 4, 60)
  const yearPillar = STEMS[yearCycle % 10] + BRANCHES[yearCycle % 12]
  const yearStem = yearCycle % 10
  const monthOrder = mod(monthBranch - 2, 12)
  const monthStem = ((yearStem % 5) * 2 + monthOrder + 2) % 10
  const monthPillar = STEMS[monthStem] + BRANCHES[monthBranch]

  // 日柱
  const dayCycle = dayCycleIndex(y, m, d)
  const dayStem = dayCycle % 10
  const dayBranch = dayCycle % 12
  const dayPillar = STEMS[dayStem] + BRANCHES[dayBranch]

  // 建除十二神按节气月支起建
  const jianchuIndex = mod(dayBranch - monthBranch, 12)
  const jianchu = JIANCHU[jianchuIndex]
  const yiJi = JIANCHU_YIJI[jianchuIndex]

  // 十二值神(黄道/黑道):青龙起例按月支推起始支
  const godStart = mod((monthBranch - 2) * 2, 12)
  const godIndex = mod(dayBranch - godStart, 12)
  const god = DAY_GODS[godIndex]
  const auspicious = AUSPICIOUS_GOD_INDEXES.includes(godIndex)

  // 冲煞:日支六冲生肖 + 三合煞方
  const chongBranch = (dayBranch + 6) % 12
  const sha = [8, 0, 4].includes(dayBranch) ? '南' : [2, 6, 10].includes(dayBranch) ? '北' : [5, 9, 1].includes(dayBranch) ? '东' : '西'

  // 节气与节日
  let term = ''
  let nextTerm = null
  for (const year of [y, y + 1]) {
    for (let i = 0; i < 24; i++) {
      const item = solarTermDate(year, i)
      if (item.num === num) term = item.name
      if (item.num > num && !nextTerm) nextTerm = { name: item.name, date: item.date }
    }
  }
  const festivals = []
  const nextLunar = lunarOf(parseYmd(shiftDate(date, 1)))
  if (nextLunar.month === 1 && nextLunar.day === 1 && !nextLunar.leap) festivals.push('除夕')
  if (!lunar.leap && LUNAR_FESTIVALS[`${lunar.month}-${lunar.day}`]) festivals.push(LUNAR_FESTIVALS[`${lunar.month}-${lunar.day}`])
  if (SOLAR_FESTIVALS[`${m}-${d}`]) festivals.push(SOLAR_FESTIVALS[`${m}-${d}`])
  const weekday = new Date(Date.UTC(y, m - 1, d)).getUTCDay()
  const nthWeekday = Math.floor((d - 1) / 7) + 1
  for (const item of WEEKDAY_FESTIVALS) {
    if (item.month === m && item.weekday === weekday && item.nth === nthWeekday) festivals.push(item.name)
  }

  return {
    date,
    solar: { year: y, month: m, day: d },
    lunar,
    pillars: {
      year: yearPillar,
      month: monthPillar,
      day: dayPillar,
      text: `${yearPillar}年 ${monthPillar}月 ${dayPillar}日`,
    },
    jianchu,
    dayGod: { name: god, auspicious },
    yi: yiJi.yi,
    ji: yiJi.ji,
    chong: { zodiac: ZODIAC[chongBranch], branch: BRANCHES[chongBranch] },
    sha,
    nayin: NAYIN[Math.floor(dayCycle / 2)],
    pengzu: [PENGZU_STEM[dayStem], PENGZU_BRANCH[dayBranch]],
    term,
    festivals,
    nextTerm,
    hours: buildHours(dayStem, dayBranch),
  }
}
