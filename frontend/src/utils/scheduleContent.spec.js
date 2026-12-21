import { describe, it, expect } from 'vitest'
import {
  isBlankScheduleContent,
  parseScheduleContent,
  scheduleContentLength,
  serializeScheduleContent,
  toggleScheduleTask,
} from './scheduleContent'

describe('日程内容解析', () => {
  it('普通文本按行拆分,保留空行', () => {
    expect(parseScheduleContent('第一行\n\n第二行')).toEqual([
      { type: 'text', checked: false, text: '第一行' },
      { type: 'text', checked: false, text: '' },
      { type: 'text', checked: false, text: '第二行' },
    ])
  })

  it('识别 - [ ] / - [x] 勾选行(大小写与缩进均可)', () => {
    const lines = parseScheduleContent('- [ ] 买牛奶\n  - [X] 交电费\n- [x] 已办')
    expect(lines).toEqual([
      { type: 'task', checked: false, text: '买牛奶' },
      { type: 'task', checked: true, text: '交电费' },
      { type: 'task', checked: true, text: '已办' },
    ])
  })

  it('普通行里出现方括号不误判为勾选行', () => {
    expect(parseScheduleContent('[链接](https://example.com)')).toEqual([
      { type: 'text', checked: false, text: '[链接](https://example.com)' },
    ])
  })

  it('空内容返回空数组,行尾 \\r\\n 归一', () => {
    expect(parseScheduleContent('')).toEqual([])
    expect(parseScheduleContent(null)).toEqual([])
    expect(parseScheduleContent('a\r\nb')).toEqual([
      { type: 'text', checked: false, text: 'a' },
      { type: 'text', checked: false, text: 'b' },
    ])
  })
})

describe('日程内容序列化与勾选切换', () => {
  it('往返解析保持一致', () => {
    const src = '说明\n- [ ] 买牛奶\n- [x] 交电费\n**加粗**'
    expect(serializeScheduleContent(parseScheduleContent(src))).toBe(src)
  })

  it('切换勾选行只改目标行', () => {
    const src = '说明\n- [ ] 买牛奶\n- [ ] 交电费'
    expect(toggleScheduleTask(src, 1, true)).toBe('说明\n- [x] 买牛奶\n- [ ] 交电费')
    expect(toggleScheduleTask(src, 2)).toBe('说明\n- [ ] 买牛奶\n- [x] 交电费')
  })

  it('索引指向普通行或越界时原样返回', () => {
    const src = '说明\n- [ ] 买牛奶'
    expect(toggleScheduleTask(src, 0, true)).toBe(src)
    expect(toggleScheduleTask(src, 9, true)).toBe(src)
    expect(toggleScheduleTask(null, 0, true)).toBe('')
  })

  it('空白判定与字符数按存储文本口径', () => {
    expect(isBlankScheduleContent('  \n\t')).toBe(true)
    expect(isBlankScheduleContent('- [ ] 买菜')).toBe(false)
    expect(scheduleContentLength('abc')).toBe(3)
    expect(scheduleContentLength(null)).toBe(0)
  })
})
