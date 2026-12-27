import { ElLoading, ElMessageBox } from 'element-plus'
import i18n from '@/i18n'
import { formatBytes } from '@/utils/backupRules'
import { ensureGameAssets } from './gameCache'

// 本机只按实际打开的游戏准备资源。两种麻将共用牌面，纸牌与四种对抗牌局共用一副牌。
export function gameAssetGroup(path) {
  const [, section, game, slug] = path.toLowerCase().split('/')
  if (section !== 'games') return
  if (['homestead', 'petlink', 'huarong', 'arrow-escape', 'embermoon'].includes(game)) return game
  if (['mahjong', 'mahjong3d'].includes(game)) return 'mahjong'
  if (['cards', 'doudizhu', 'guandan', 'baohuang', 'gouji'].includes(game)) return 'poker'
  if (game === 'embed' && ['space-cadet', 'bubble', 'trex'].includes(slug)) return slug
}

export async function prepareGame(to, from) {
  const group = gameAssetGroup(to.path)
  if (!group) return
  const { t } = i18n.global
  for (;;) {
    let loading
    try {
      await ensureGameAssets(group, (done, total) => {
        const text = t('games.assetDownload', { done: formatBytes(done), total: formatBytes(total) })
        if (loading) loading.setText(text)
        else loading = ElLoading.service({ lock: true, text })
      })
      return
    } catch (error) {
      console.warn('[game-assets]', group, error)
    } finally {
      loading?.close()
    }
    try {
      await ElMessageBox.confirm(t('games.assetFailed'), t('games.loadFailed'), {
        confirmButtonText: t('common.retry'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      })
    } catch {
      return from.matched.length ? false : { name: 'Games', replace: true }
    }
  }
}
