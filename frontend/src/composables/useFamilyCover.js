import { ref, watch } from 'vue'
import { familyApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { assetUrl } from '@/utils/assetUrl'
import { isIOSApp } from '@/utils/platform'

// WKWebView 的跨站图片可能没有登录 Cookie。仅在 iOS 登录后用已有的 Bearer 通道读本站封面。
// 临时地址只用于展示，不写回家庭资料，也不跨账号、家庭保留。
export function useFamilyCover(source) {
  const user = useUserStore()
  const image = ref('')
  const session = () => (isIOSApp() && user.isLoggedIn ? `${user.userInfo?.id}/${user.userInfo?.familyId}` : '')

  watch(
    [source, session],
    async ([url, signedIn], _, onCleanup) => {
      image.value = ''
      if (!url) return
      const controller = new AbortController()
      const pending = signedIn && familyApi.coverBlob(url, controller.signal)
      if (!pending) {
        image.value = assetUrl(url)
        return
      }

      let objectUrl
      onCleanup(() => {
        controller.abort()
        if (objectUrl) URL.revokeObjectURL(objectUrl)
      })
      try {
        const blob = await pending
        if (controller.signal.aborted || !blob.size || !blob.type.startsWith('image/')) return
        objectUrl = URL.createObjectURL(blob)
        image.value = objectUrl
      } catch {
        // 已换图、不可读或断网时保持占位。
      }
    },
    { immediate: true },
  )
  return image
}
