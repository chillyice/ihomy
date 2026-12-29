// 宽度按内容任务分配。阅读保持原行宽，媒体、管理和分栏页可以利用更大的窗口。
const spacious = new Set([
  '/album',
  '/cinema',
  '/library',
  '/plan',
  '/chat',
  '/book',
  '/health',
  '/item',
  '/ops',
  '/settings',
  '/storage/files',
])
export function isWorkspace(path) {
  return spacious.has(path) || /^\/album\/\d+$/.test(path)
}

// 工作页给文字与操作留稳定背景；游戏、独立产品和首页保留自身氛围。
export function lightScene(path) {
  if (/^\/(blog|diary|library)(\/|$)/.test(path)) return 'reading'
  if (isWorkspace(path) || /^\/(login|reset-password|vault|loan|tools|task|member|iot)(\/|$)/.test(path)) return 'work'
  return 'ambient'
}

export function compactDashboard(width, height) {
  // 画布不够容纳三列时，用只读的流式排列，保留桌面端的原始比例坐标。
  return width < 910 || height < 620
}

export function dashboardOrder(widgets) {
  return [...widgets].sort((a, b) => a.y - b.y || a.x - b.x)
}

// iOS 通常只缩小可见视口，部分 Android 容器会一起缩小布局视口。
// 放大页面和电脑拖动窗口都不应触发软键盘布局。
export function chatKeyboardFrame({ active, touch, restingHeight, layoutHeight, viewport }) {
  if (!active || (viewport?.scale && viewport.scale !== 1)) return null
  const height = viewport?.height || layoutHeight
  const fullHeight = touch ? Math.max(restingHeight, layoutHeight) : layoutHeight
  if (fullHeight - height <= 90) return null
  return { '--keyboard-top': (viewport?.offsetTop || 0) + 'px', '--keyboard-height': height + 'px' }
}
