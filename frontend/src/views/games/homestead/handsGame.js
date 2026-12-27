// 开局与完局均核对。开局时的练习局不能因轮询补货而悄悄转为付费工作。
export function practiceReason(row, full, queue, tail) {
  if (!row) return 'empty'
  if (row.state === 'MATERIALS') return 'missing'
  if (row.state !== 'READY') return 'locked'
  if (full) return 'full'
  if (queue.some((job) => !job.times)) return 'endless'
  if (row.inputs.length && queue.length && !(tail >= 1)) return 'reserved'
  return ''
}

export function gameTier(row, tier) {
  if (tier) return tier
  return Number(row?.definition?.tier || row?.code?.match(/_T([1-9])_/u)?.[1]) || 1
}

const zh = {
  preparing: '正在准备器具…',
  back: '返回',
  room: '看场地',
  target: '更换目标并重新开始',
  empty: '这里还没有可用的目标',
  locked: '尚未解锁',
  missing: '缺 {items}',
  full: '队列已满',
  endless: '有无限次工作',
  reserved: '队尾余料不足或待核实',
  practice: '练习 · 不扣料',
  practiceDone: '练成了 · 未扣料',
  again: '再来一局',
  ready: '重新开局',
  choice: '仅练习',
  send: '完成后开工 1 次',
  wait: '完成后排队 1 次',
  submitting: '正在开工…',
  accepted: '已开工 1 次',
  queued: '已加入队尾 1 次',
  failed: '未确认开工，请查看队列',
  changed: '条件有变，本局未提交',
  queue: '队列',
  inspect: '查看{item}来源',
  noCost: '无需材料',
}
const en = {
  preparing: 'Preparing tools…',
  back: 'Back',
  room: 'Site',
  target: 'Change target and restart',
  empty: 'No targets here yet',
  locked: 'Locked',
  missing: 'Need {items}',
  full: 'Queue full',
  endless: 'Endless job ahead',
  reserved: 'Stock at queue end insufficient or unknown',
  practice: 'Practice · free',
  practiceDone: 'Practice complete · free',
  again: 'Again',
  ready: 'Restart',
  choice: 'Practice only',
  send: 'Win to start 1 run',
  wait: 'Win to queue 1 run',
  submitting: 'Sending…',
  accepted: 'Started 1 run',
  queued: 'Queued 1 run',
  failed: 'Unconfirmed. Check queue.',
  changed: 'Conditions changed. No job sent.',
  queue: 'Queue',
  inspect: 'Find {item}',
  noCost: 'No supplies needed',
}
export const handsMessages = { zh, 'zh-CN': zh, en }
