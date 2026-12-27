import { describe, it, expect } from 'vitest'
import { isMobileGamePath, isMobileHomePath, mobileHeaderTitleKey } from './mobileNav'

// 回归:经典首页由 '/' 迁到 '/home' 后,移动三 Tab 判据一度仍只认 '/',导致移动端渲染桌面首页且无底部 TabBar
describe('isMobileHomePath', () => {
  it('同时认 /home 与 /(路由把 / 重定向到 /home)', () => {
    expect(isMobileHomePath('/home')).toBe(true)
    expect(isMobileHomePath('/')).toBe(true)
  })

  it('子页面不算首页(否则子页面会被塞进 TabBar 外壳)', () => {
    for (const p of ['/blog', '/help', '/tools', '/home/extra', '/diary/book/2']) {
      expect(isMobileHomePath(p)).toBe(false)
    }
  })
})

describe('isMobileGamePath', () => {
  it('正在玩的路由进入沉浸态(收起页头/底栏)', () => {
    for (const p of [
      '/games/petlink',
      '/games/sudoku',
      '/games/embermoon',
      '/games/arrow-escape',
      '/games/huarong',
      '/games/2048',
      '/games/minesweeper',
      '/games/cards',
      '/games/cards/klondike',
      '/games/tetris',
      '/games/eight-ball',
      '/games/chinese-checkers',
      '/games/gomoku',
      '/games/snake',
      '/games/snake/match/9',
      '/games/mahjong',
      '/games/mahjong3d',
      '/games/ludo',
      '/games/doudizhu',
      '/games/guandan',
      '/games/baohuang',
      '/games/gouji',
      '/games/play/12',
      '/games/web/12',
      '/games/embed/2048',
      '/tools/gba',
      '/tools/flash',
    ]) {
      expect(isMobileGamePath(p), p).toBe(true)
    }
  })

  it('大厅/房间/对战详情/桌面游戏信息页保留正常外壳', () => {
    for (const p of ['/games', '/games/room/3', '/games/match/3', '/games/match', '/tools', '/tools/color', '/home', '']) {
      expect(isMobileGamePath(p), p).toBe(false)
    }
  })
})

describe('mobileHeaderTitleKey', () => {
  it('V10.26 补齐的路径都有标题键(此前进了子页面模式页头空白)', () => {
    const paths = [
      '/announcement',
      '/recycle',
      '/iot',
      '/weather',
      '/storage/files',
      '/tools',
      '/tools/mindmap',
      '/tools/ai-playground',
      '/tools/light-lab',
      '/tools/flash',
      '/tools/gba',
      '/games',
      '/games/petlink',
      '/games/embermoon',
      '/games/arrow-escape',
      '/games/huarong',
      '/games/eight-ball',
      '/games/chinese-checkers',
      '/games/gomoku',
      '/games/play/12',
      '/games/web/12',
      '/help',
      '/reset-password',
    ]
    for (const p of paths) {
      expect(mobileHeaderTitleKey(p), p).toBeTruthy()
    }
  })

  it('详情页与新建/编辑页取不同文案键(新建无 id 也要命中文案,旧判据 includes("/edit/") 会漏)', () => {
    expect(mobileHeaderTitleKey('/blog/9')).toBe('mobile.title.blogDetail')
    expect(mobileHeaderTitleKey('/blog/edit')).toBe('mobile.title.blogEdit')
    expect(mobileHeaderTitleKey('/blog/edit/9')).toBe('mobile.title.blogEdit')
    expect(mobileHeaderTitleKey('/library/3')).toBe('mobile.title.bookDetail')
    expect(mobileHeaderTitleKey('/library/edit')).toBe('mobile.title.bookEdit')
    expect(mobileHeaderTitleKey('/kitchen/recipe/8')).toBe('mobile.title.recipeDetail')
    expect(mobileHeaderTitleKey('/kitchen/recipe/8/edit')).toBe('mobile.title.recipeEdit')
    expect(mobileHeaderTitleKey('/kitchen/recipe/new')).toBe('mobile.title.recipeEdit')
    expect(mobileHeaderTitleKey('/kitchen/ingredients')).toBe('mobile.title.ingredients')
    expect(mobileHeaderTitleKey('/diary/book/2')).toBe('diary.title')
    expect(mobileHeaderTitleKey('/diary/edit')).toBe('mobile.title.diaryWrite')
    expect(mobileHeaderTitleKey('/diary/edit/2')).toBe('mobile.title.diaryWrite')
  })

  it.each([
    ['/notification', 'nav.notifications'],
    ['/shared', 'shared.title'],
    ['/share', 'shareInbox.title'],
    ['/health', 'settings.cat.health'],
    ['/health/shared/example', 'settings.cat.health'],
    ['/storage/baidu/callback', 'storage.baidu.cbTitle'],
    ['/tools/pdf', 'tools.pdf.title'],
    ['/tools/world-time', 'tools.worldTime.title'],
    ['/tools/almanac', 'tools.almanac.title'],
    ['/tools/markdown', 'tools.markdown.title'],
    ['/games/match/7', 'games.title'],
    ['/games/room/7', 'games.title'],
  ])('%s 的手机页头使用现有双语标题', (path, title) => {
    expect(mobileHeaderTitleKey(path)).toBe(title)
  })

  it('独立产品页与未知路径返回空串(页头只留返回按钮)', () => {
    for (const p of ['/kada', '/wallpaper', '/nope', '']) {
      expect(mobileHeaderTitleKey(p)).toBe('')
    }
  })
})
