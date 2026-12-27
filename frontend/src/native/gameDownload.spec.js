import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ElLoading, ElMessageBox } from 'element-plus'
import { ensureGameAssets } from './gameCache'
import { gameAssetGroup, prepareGame } from './gameDownload'

vi.mock('element-plus', () => ({ ElLoading: { service: vi.fn() }, ElMessageBox: { confirm: vi.fn() } }))
vi.mock('@/i18n', () => ({ default: { global: { t: (key) => key } } }))
vi.mock('./gameCache', () => ({ ensureGameAssets: vi.fn() }))

describe('游戏资源路由守卫', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('首页、大厅、房间和无素材玩法不下载', async () => {
    for (const path of ['/', '/games', '/games/room/1', '/games/embed/xiangqi', '/games/sudoku']) {
      expect(gameAssetGroup(path)).toBeUndefined()
      await prepareGame({ path }, {})
    }
    expect(ensureGameAssets).not.toHaveBeenCalled()
  })

  it('每种牌面只需下载一次，其他玩法独立', () => {
    for (const game of ['cards', 'cards/klondike', 'guandan', 'doudizhu', 'baohuang', 'gouji']) {
      expect(gameAssetGroup('/games/' + game)).toBe('poker')
    }
    for (const game of ['mahjong', 'mahjong3d']) expect(gameAssetGroup('/games/' + game)).toBe('mahjong')
    for (const game of ['homestead', 'huarong', 'petlink', 'arrow-escape', 'embermoon']) {
      expect(gameAssetGroup('/games/' + game)).toBe(game)
    }
    for (const game of ['space-cadet', 'trex', 'bubble']) expect(gameAssetGroup('/games/embed/' + game)).toBe(game)
  })

  it('网络失败关闭进度层，确认后重新准备再放行', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const close = vi.fn()
    ElLoading.service.mockReturnValue({ close })
    ensureGameAssets.mockImplementationOnce(async (_, progress) => {
      progress(0, 100)
      throw new Error('offline')
    })
    ElMessageBox.confirm.mockResolvedValueOnce('confirm')
    expect(await prepareGame({ path: '/games/petlink' }, {})).toBeUndefined()
    expect(ensureGameAssets).toHaveBeenCalledTimes(2)
    expect(close).toHaveBeenCalledOnce()
    warn.mockRestore()
  })

  it('取消时留在原页，冷启动直达则回大厅', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    for (const matched of [[], [{}]]) {
      ensureGameAssets.mockRejectedValueOnce(new Error('offline'))
      ElMessageBox.confirm.mockRejectedValueOnce('cancel')
      expect(await prepareGame({ path: '/games/homestead' }, { matched })).toEqual(
        matched.length ? false : { name: 'Games', replace: true },
      )
    }
    warn.mockRestore()
  })
})
