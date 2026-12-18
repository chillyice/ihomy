// 健康指标目录(前端唯一来源):code / 分组 / 周期 / 单位与后端 common/HealthMetric 同口径。
// 指标名走 i18n(health.metrics.*),单位符号原样显示,文字单位通过 unitKey 翻译。
// 取值精度也在这里定死,首页卡与 /health 页共用,避免同一指标两处显示不同小数位。

export const HEALTH_METRICS = {
  // 睡眠(会话型,走 sleep 表;单列在这里只为统一名称与单位)
  SLEEP: { group: 'SLEEP', period: 'SESSION', unit: 'min', digits: 0, nameKey: 'health.metrics.sleep' },
  // 活动(按天汇总)
  STEPS: { group: 'ACTIVITY', period: 'DAY', unit: '', digits: 0, nameKey: 'health.metrics.steps' },
  DISTANCE: { group: 'ACTIVITY', period: 'DAY', unit: 'km', digits: 1, nameKey: 'health.metrics.distance' },
  ACTIVE_ENERGY: { group: 'ACTIVITY', period: 'DAY', unit: 'kcal', digits: 0, nameKey: 'health.metrics.activeEnergy' },
  TOTAL_ENERGY: { group: 'ACTIVITY', period: 'DAY', unit: 'kcal', digits: 0, nameKey: 'health.metrics.totalEnergy' },
  FLIGHTS: { group: 'ACTIVITY', period: 'DAY', unit: '', digits: 0, nameKey: 'health.metrics.flights' },
  EXERCISE_MIN: { group: 'ACTIVITY', period: 'DAY', unit: 'min', digits: 0, nameKey: 'health.metrics.exerciseMin' },
  STAND_HOUR: { group: 'ACTIVITY', period: 'DAY', unit: 'h', digits: 1, nameKey: 'health.metrics.standHour' },
  STAND_TIME_MIN: { group: 'ACTIVITY', period: 'DAY', unit: 'min', digits: 0, nameKey: 'health.metrics.standTimeMin' },
  MINDFUL_MIN: { group: 'ACTIVITY', period: 'DAY', unit: 'min', digits: 0, nameKey: 'health.metrics.mindfulMin' },
  // 体征(心率/血氧等是瞬时点,静息心率/HRV 是每天一个)
  HEART_RATE: { group: 'VITAL', period: 'POINT', unit: 'bpm', digits: 0, nameKey: 'health.metrics.heartRate' },
  RESTING_HR: { group: 'VITAL', period: 'DAY', unit: 'bpm', digits: 0, nameKey: 'health.metrics.restingHr' },
  HEART_RATE_RECOVERY: { group: 'VITAL', period: 'DAY', unit: 'bpm', digits: 0, nameKey: 'health.metrics.heartRateRecovery' },
  HRV: { group: 'VITAL', period: 'DAY', unit: 'ms', digits: 0, nameKey: 'health.metrics.hrv' },
  SPO2: { group: 'VITAL', period: 'POINT', unit: '%', digits: 0, nameKey: 'health.metrics.spo2' },
  RESP_RATE: {
    group: 'VITAL',
    period: 'DAY',
    unit: '次/分',
    unitKey: 'health.units.breathsPerMin',
    digits: 1,
    nameKey: 'health.metrics.respRate',
  },
  BODY_TEMP: { group: 'VITAL', period: 'POINT', unit: '°C', digits: 1, nameKey: 'health.metrics.bodyTemp' },
  BASAL_TEMP: { group: 'VITAL', period: 'DAY', unit: '°C', digits: 2, nameKey: 'health.metrics.basalTemp' },
  BLOOD_GLUCOSE: { group: 'VITAL', period: 'POINT', unit: 'mmol/L', digits: 1, nameKey: 'health.metrics.bloodGlucose' },
  BP_SYSTOLIC: { group: 'VITAL', period: 'POINT', unit: 'mmHg', digits: 0, nameKey: 'health.metrics.bpSystolic' },
  BP_DIASTOLIC: { group: 'VITAL', period: 'POINT', unit: 'mmHg', digits: 0, nameKey: 'health.metrics.bpDiastolic' },
  // 身体成分
  WEIGHT: { group: 'BODY', period: 'POINT', unit: 'kg', digits: 1, nameKey: 'health.metrics.weight' },
  BODY_FAT: { group: 'BODY', period: 'POINT', unit: '%', digits: 1, nameKey: 'health.metrics.bodyFat' },
  BMI: { group: 'BODY', period: 'POINT', unit: '', digits: 1, nameKey: 'health.metrics.bmi' },
  HEIGHT: { group: 'BODY', period: 'POINT', unit: 'cm', digits: 0, nameKey: 'health.metrics.height' },
  WAIST: { group: 'BODY', period: 'POINT', unit: 'cm', digits: 1, nameKey: 'health.metrics.waist' },
  // 步态(手机/手表自动采集,按天给平均值;后端分组 GAIT,页面上跟活动一起看)
  WALKING_SPEED: { group: 'ACTIVITY', period: 'DAY', unit: 'km/h', digits: 1, nameKey: 'health.metrics.walkingSpeed' },
  WALKING_STEP_LENGTH: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: 'cm',
    digits: 1,
    nameKey: 'health.metrics.walkingStepLength',
  },
  WALKING_DOUBLE_SUPPORT: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: '%',
    digits: 1,
    nameKey: 'health.metrics.walkingDoubleSupport',
  },
  WALKING_ASYMMETRY: { group: 'ACTIVITY', period: 'DAY', unit: '%', digits: 1, nameKey: 'health.metrics.walkingAsymmetry' },
  WALKING_STEADINESS: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: '%',
    digits: 1,
    nameKey: 'health.metrics.walkingSteadiness',
  },
  // 音量暴露(耳机/环境声级,按天一个平均声级;后端分组 AUDIO)
  HEADPHONE_AUDIO: { group: 'VITAL', period: 'DAY', unit: 'dB', digits: 0, nameKey: 'health.metrics.headphoneAudio' },
  AMBIENT_AUDIO: { group: 'VITAL', period: 'DAY', unit: 'dB', digits: 0, nameKey: 'health.metrics.ambientAudio' },
  // 体能(后端归 FITNESS)。跑步指标是每日均值,单次训练记录另列。
  VO2MAX: { group: 'VITAL', period: 'DAY', unit: 'ml/kg/min', digits: 1, nameKey: 'health.metrics.vo2max' },
  RUNNING_SPEED: { group: 'ACTIVITY', period: 'DAY', unit: 'km/h', digits: 2, nameKey: 'health.metrics.runningSpeed' },
  RUNNING_POWER: { group: 'ACTIVITY', period: 'DAY', unit: 'W', digits: 0, nameKey: 'health.metrics.runningPower' },
  RUNNING_STRIDE_LENGTH: { group: 'ACTIVITY', period: 'DAY', unit: 'm', digits: 2, nameKey: 'health.metrics.runningStrideLength' },
  RUNNING_GROUND_CONTACT_TIME: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: 'ms',
    digits: 0,
    nameKey: 'health.metrics.runningGroundContactTime',
  },
  RUNNING_VERTICAL_OSCILLATION: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: 'cm',
    digits: 1,
    nameKey: 'health.metrics.runningVerticalOscillation',
  },
  RUNNING_CADENCE: {
    group: 'ACTIVITY',
    period: 'DAY',
    unit: '步/分',
    unitKey: 'health.units.stepsPerMin',
    digits: 0,
    nameKey: 'health.metrics.runningCadence',
  },
}

/** 各 tab 要展示的指标(顺序即卡片顺序);睡眠单独一页,不在此列。
 *  体征页除心率/血氧外还列血糖、收缩压/舒张压、呼吸频率与最大摄氧量(手表有就自动出现,没有就是空态);
 *  活动页补正念与爬楼。新增指标仍按目录加一行,这里只决定挂在哪个 tab。 */
export const TAB_METRICS = {
  ACTIVITY: [
    'STEPS',
    'DISTANCE',
    'ACTIVE_ENERGY',
    'TOTAL_ENERGY',
    'EXERCISE_MIN',
    'STAND_TIME_MIN',
    'STAND_HOUR',
    'MINDFUL_MIN',
    'FLIGHTS',
    'WALKING_SPEED',
    'WALKING_STEP_LENGTH',
    'WALKING_DOUBLE_SUPPORT',
    'WALKING_ASYMMETRY',
    'WALKING_STEADINESS',
    'RUNNING_SPEED',
    'RUNNING_POWER',
    'RUNNING_STRIDE_LENGTH',
    'RUNNING_CADENCE',
    'RUNNING_GROUND_CONTACT_TIME',
    'RUNNING_VERTICAL_OSCILLATION',
  ],
  VITAL: [
    'HEART_RATE',
    'RESTING_HR',
    'HEART_RATE_RECOVERY',
    'HRV',
    'SPO2',
    'BODY_TEMP',
    'BASAL_TEMP',
    'BLOOD_GLUCOSE',
    'BP_SYSTOLIC',
    'BP_DIASTOLIC',
    'RESP_RATE',
    'VO2MAX',
    'HEADPHONE_AUDIO',
    'AMBIENT_AUDIO',
  ],
  BODY: ['WEIGHT', 'BODY_FAT', 'BMI', 'HEIGHT', 'WAIST'],
}

/** 指标码归一(大小写不敏感),未知返回 null */
export const metricDef = (code) => HEALTH_METRICS[String(code || '').toUpperCase()] || null

export const metricName = (t, code) => {
  const d = metricDef(code)
  return d ? t(d.nameKey) : String(code || '')
}

export const metricUnit = (code, t) => {
  const def = metricDef(code)
  return t && def?.unitKey ? t(def.unitKey) : def?.unit || ''
}

/** 指标周期:DAY = 每天一个汇总;POINT = 时刻点;SESSION = 睡眠会话 */
export const periodOf = (code) => (metricDef(code) || {}).period || 'DAY'

/** 单指标取值格式化(缺数据返回 —,不补 0) */
export const formatMetric = (code, value) => {
  if (value == null || value === '') return '—'
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  return num.toFixed((metricDef(code) || {}).digits ?? 0)
}

/** 带单位的一行文案(单位为空时不加空格后缀) */
export const withUnit = (code, text, t) => {
  const unit = metricUnit(code, t)
  if (!unit || text === '—') return text
  return `${text} ${unit}`
}

/** 训练类型目录:与后端 common/HealthWorkout.TYPES、字典 health_workout_type 同口径。
 *  上报端传 Apple 的 HKWorkoutActivityTypeXxx 也行,服务端归一成这里的码;认不出的归 OTHER。 */
export const WORKOUT_TYPES = [
  { code: 'WALKING', labelKey: 'health.workout.walking' },
  { code: 'RUNNING', labelKey: 'health.workout.running' },
  { code: 'CYCLING', labelKey: 'health.workout.cycling' },
  { code: 'HIKING', labelKey: 'health.workout.hiking' },
  { code: 'SWIMMING', labelKey: 'health.workout.swimming' },
  { code: 'BADMINTON', labelKey: 'health.workout.badminton' },
  { code: 'BASKETBALL', labelKey: 'health.workout.basketball' },
  { code: 'FOOTBALL', labelKey: 'health.workout.football' },
  { code: 'STRENGTH', labelKey: 'health.workout.strength' },
  { code: 'YOGA', labelKey: 'health.workout.yoga' },
  { code: 'CARDIO', labelKey: 'health.workout.cardio' },
  { code: 'MIND_BODY', labelKey: 'health.workout.mindBody' },
  { code: 'OTHER', labelKey: 'health.workout.other' },
]

/** 训练类型文案(未知码原样回显,不吞掉数据) */
export const workoutLabel = (t, code) => {
  const code0 = String(code || '').toUpperCase()
  const hit = WORKOUT_TYPES.find((w) => w.code === code0)
  return hit ? t(hit.labelKey) : code0 || '—'
}

/** 睡眠分钟 → { h, m }(四舍五入到分钟,不出现 60 分) */
export const sleepHM = (min) => {
  if (min == null || !Number.isFinite(Number(min))) return null
  const total = Math.max(0, Math.round(Number(min)))
  let h = Math.floor(total / 60)
  let m = total % 60
  if (m === 60) {
    h += 1
    m = 0
  }
  return { h, m }
}

/** 睡眠时长文案:≥1 小时走「x 小时 y 分」,否则只写分钟 */
export const sleepText = (t, min) => {
  const hm = sleepHM(min)
  if (!hm) return '—'
  return hm.h ? t('health.hm', { h: hm.h, m: hm.m }) : t('health.m', { n: hm.m })
}

/** 睡眠分期:顺序即 stacked bar 顺序(清醒在顶) + 深色主题下的颜色变量 */
export const SLEEP_STAGES = [
  { code: 'AWAKE', color: 'var(--health-stage-awake)', labelKey: 'health.stage.awake' },
  { code: 'REM', color: 'var(--health-stage-rem)', labelKey: 'health.stage.rem' },
  { code: 'LIGHT', color: 'var(--health-stage-light)', labelKey: 'health.stage.light' },
  { code: 'DEEP', color: 'var(--health-stage-deep)', labelKey: 'health.stage.deep' },
  { code: 'INBED', color: 'var(--health-stage-inbed)', labelKey: 'health.stage.inbed' },
  { code: 'UNKNOWN', color: 'var(--health-stage-unknown)', labelKey: 'health.stage.unknown' },
]

export const stageMeta = (code) => SLEEP_STAGES.find((s) => s.code === String(code || '').toUpperCase()) || null

/** 入睡时刻(ISO/本地时间字符串)→ HH:MM;解析失败返回 — */
export const clockText = (value) => {
  if (!value) return '—'
  const m = String(value).match(/T(\d{2}):(\d{2})/)
  if (m) return `${m[1]}:${m[2]}`
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return '—'
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** 日期短标签(M/D),图表横轴用 */
export const dayLabel = (date) => {
  if (!date) return ''
  const m = String(date).match(/^\d{4}-(\d{2})-(\d{2})/)
  if (m) return `${Number(m[1])}/${Number(m[2])}`
  const d = new Date(date)
  return Number.isNaN(d.getTime()) ? String(date) : `${d.getMonth() + 1}/${d.getDate()}`
}
