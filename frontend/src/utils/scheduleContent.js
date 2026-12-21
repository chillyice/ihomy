// 日程内容的轻量格式:普通文本 + 行内 Markdown(加粗/斜体/下划线/删除线),
// 以 `- [ ] ` / `- [x] ` 开头的行是勾选条目(GFM 任务行,原样可读、老数据天然兼容)。
// 解析/序列化/勾选切换全部是纯函数,编辑器与详情页共用同一份口径。

const TASK_RE = /^\s*[-*]\s+\[([ xX])\]\s?(.*)$/

/** 文本 → [{ type: 'text'|'task', checked, text }],空内容返回空数组 */
export function parseScheduleContent(raw) {
  const text = raw == null ? '' : String(raw)
  if (!text) return []
  return text
    .replace(/\r\n?/g, '\n')
    .split('\n')
    .map((line) => {
      const m = line.match(TASK_RE)
      if (m) return { type: 'task', checked: m[1].toLowerCase() === 'x', text: m[2] || '' }
      return { type: 'text', checked: false, text: line }
    })
}

/** 行数组 → 存储文本(任务行带 `- [ ]` / `- [x]` 前缀) */
export function serializeScheduleContent(lines = []) {
  return (lines || [])
    .map((line) => {
      if (line?.type === 'task') return `${line.checked ? '- [x]' : '- [ ]'} ${line.text || ''}`.trimEnd()
      return line?.text || ''
    })
    .join('\n')
}

/** 切换某一勾选条目的完成态,返回新内容;索引无效或不是勾选行时原样返回 */
export function toggleScheduleTask(raw, index, checked) {
  const lines = parseScheduleContent(raw)
  const line = lines[index]
  if (!line || line.type !== 'task') return raw == null ? '' : String(raw)
  line.checked = checked == null ? !line.checked : !!checked
  return serializeScheduleContent(lines)
}

/** 内容是否为空(空白行不算内容) */
export function isBlankScheduleContent(raw) {
  return !parseScheduleContent(raw).some((line) => line.text.trim())
}

/** 内容字符数(按存储文本,与 maxlength 同口径) */
export function scheduleContentLength(raw) {
  return raw == null ? 0 : String(raw).length
}
