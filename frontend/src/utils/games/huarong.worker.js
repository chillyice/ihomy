import { solve } from './huarong'

// 仅在按下提示或演示时求解，搜索经典局也不阻塞棋盘拖动。
self.onmessage = ({ data }) => self.postMessage(solve(data))
