import { ref, watch } from 'vue'
const defaults = () => ({
  style: 'natural',
  miniMap: false,
  furniture: true,
  captions: false,
  labels: true,
  background: true,
  dimensions: true,
})
const key = (identity) => 'ihomy:plan:layers:' + identity
export function usePlanPreferences(identity) {
  const layers = ref(defaults())
  watch(
    identity,
    (who) => {
      const fresh = defaults()
      try {
        const saved = JSON.parse(localStorage.getItem(key(who)) || '{}')
        if (['natural', 'sketch', 'crayon'].includes(saved.style)) fresh.style = saved.style
        for (const k of ['miniMap', 'furniture', 'captions', 'labels', 'background', 'dimensions'])
          if (typeof saved[k] === 'boolean') fresh[k] = saved[k]
      } catch {
        /* 没有本机存储时仍然能编辑。 */
      }
      layers.value = fresh
    },
    { immediate: true, flush: 'sync' },
  )
  watch(
    layers,
    (settings) => {
      try {
        localStorage.setItem(key(identity.value), JSON.stringify(settings))
      } catch {
        /* 本次会话仍然生效 */
      }
    },
    { deep: true },
  )
  return layers
}
