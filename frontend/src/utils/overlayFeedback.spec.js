import { describe, it, expect, vi, beforeEach, afterAll } from 'vitest'

const ep = vi.hoisted(() => ({
  message: vi.fn(),
  messageApi: vi.fn(),
  box: vi.fn(),
  confirm: vi.fn(),
  alert: vi.fn(),
  prompt: vi.fn(),
  notify: vi.fn(),
  notifyApi: vi.fn(),
}))

vi.mock('element-plus', () => {
  const ElMessage = vi.fn(ep.message)
  for (const type of ['primary', 'success', 'info', 'warning', 'error']) {
    ElMessage[type] = vi.fn(ep.messageApi)
  }
  ElMessage.closeAll = vi.fn()
  const ElMessageBox = vi.fn(ep.box)
  for (const type of ['confirm', 'alert', 'prompt']) ElMessageBox[type] = vi.fn(ep[type])
  ElMessageBox.close = vi.fn()
  const ElNotification = vi.fn(ep.notify)
  for (const type of ['success', 'info', 'warning', 'error']) ElNotification[type] = vi.fn(ep.notifyApi)
  ElNotification.closeAll = vi.fn()
  return { ElMessage, ElMessageBox, ElNotification }
})

const { ElMessage, ElMessageBox, ElNotification, overlayAppendTo } = await import('./overlayFeedback')

// 纯 node 环境没有 DOM,只需 document 的全屏字段
const previousDocument = globalThis.document
const doc = {
  fullscreenElement: null,
  documentElement: { id: 'html' },
  body: { id: 'body' },
}
globalThis.document = doc
const panel = { id: 'panel' }

afterAll(() => {
  if (previousDocument === undefined) delete globalThis.document
  else globalThis.document = previousDocument
})

beforeEach(() => {
  vi.clearAllMocks()
  doc.fullscreenElement = null
})

describe('overlayAppendTo 取全屏挂载目标', () => {
  it('非全屏返回 undefined,走默认 body', () => {
    expect(overlayAppendTo()).toBeUndefined()
  })

  it('整文档全屏时 body 仍在被绘制范围,返回 undefined', () => {
    doc.fullscreenElement = doc.documentElement
    expect(overlayAppendTo()).toBeUndefined()
  })

  it('元素级全屏返回该全屏元素', () => {
    doc.fullscreenElement = panel
    expect(overlayAppendTo()).toBe(panel)
  })
})

describe('ElMessage 全屏时挂回全屏元素', () => {
  it('字符串提示在全屏时带上 appendTo', () => {
    doc.fullscreenElement = panel
    ElMessage.error('出错了')
    expect(ep.messageApi).toHaveBeenCalledWith({ message: '出错了', appendTo: panel })
  })

  it('非全屏保持原有字符串入参', () => {
    ElMessage.error('出错了')
    expect(ep.messageApi).toHaveBeenCalledWith('出错了')
  })

  it('选项对象在全屏时补 appendTo,调用方显式 appendTo 不被覆盖', () => {
    doc.fullscreenElement = panel
    ElMessage({ message: 'hi' })
    expect(ep.message).toHaveBeenCalledWith({ message: 'hi', appendTo: panel })
    ElMessage.error({ message: 'body', appendTo: doc.body })
    expect(ep.messageApi).toHaveBeenCalledWith({ message: 'body', appendTo: doc.body })
  })
})

describe('ElMessageBox 全屏时挂回全屏元素', () => {
  it('confirm(消息, 标题, 选项) 补 appendTo', () => {
    doc.fullscreenElement = panel
    ElMessageBox.confirm('确认?', '新游戏', { type: 'warning' })
    expect(ep.confirm).toHaveBeenCalledWith('确认?', '新游戏', { type: 'warning', appendTo: panel })
  })

  it('confirm(消息, 选项) 标题为对象时同样补 appendTo', () => {
    doc.fullscreenElement = panel
    ElMessageBox.confirm('确认?', { type: 'warning' })
    expect(ep.confirm).toHaveBeenCalledWith('确认?', { type: 'warning', appendTo: panel })
  })

  it('非全屏不改变调用参数', () => {
    ElMessageBox.confirm('确认?', '标题', { type: 'warning' })
    expect(ep.confirm).toHaveBeenCalledWith('确认?', '标题', { type: 'warning' })
  })
})

describe('ElNotification 全屏时挂回全屏元素', () => {
  it('通知选项补 appendTo', () => {
    doc.fullscreenElement = panel
    ElNotification.success({ title: '同步', message: '完成' })
    expect(ep.notifyApi).toHaveBeenCalledWith({ title: '同步', message: '完成', appendTo: panel })
  })

  it('非全屏保持原选项', () => {
    ElNotification({ title: '同步', message: '完成' })
    expect(ep.notify).toHaveBeenCalledWith({ title: '同步', message: '完成' })
  })
})
