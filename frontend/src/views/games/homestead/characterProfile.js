import { computed, provide, ref, watch } from 'vue'
import { userPrefApi } from '@/api'
import { readPref } from '@/utils/userPref'

export const characterKey = Symbol('homestead-character')
const pref = 'homestead.appearance.v1'
export const features = {
  gender: ['male', 'female'],
  shape: ['classic', 'oval', 'roundFace'],
  hair: ['bun', 'bob', 'braid'],
  brows: ['arched', 'straight'],
  eyes: ['soft', 'almond'],
  nose: ['softNose', 'angular'],
  mouth: ['smile', 'neutral'],
  ears: ['small', 'round'],
}
export function normalizeAppearance(value) {
  const choices = Object.fromEntries(
    Object.entries(features).map(([field, options]) => [field, options.includes(value?.[field]) ? value[field] : options[0]]),
  )
  const bounded = (number) => (Number.isFinite(number) ? Math.max(-3, Math.min(3, Math.round(number))) : 0)
  return { ...choices, eyeSpacing: bounded(value?.eyeSpacing), mouthWidth: bounded(value?.mouthWidth) }
}
function parse(raw) {
  try {
    return normalizeAppearance(JSON.parse(raw))
  } catch {
    return normalizeAppearance()
  }
}
export function provideCharacter(user, slotRows, skillName) {
  const account = computed(() => (user.isLoggedIn ? user.userInfo?.id : null))
  const appearance = ref(normalizeAppearance())
  const busy = ref(false)
  let generation = 0
  const cache = (id) => 'ihomy:' + pref + ':' + id
  watch(
    account,
    async (id) => {
      const request = ++generation
      appearance.value = parse(id ? readPref(cache(id)) : null)
      busy.value = !!id
      if (!id) return
      try {
        const prefs = await userPrefApi.all()
        if (request === generation && prefs?.[pref]) {
          appearance.value = parse(prefs[pref])
          cacheLocal(id, appearance.value)
        }
      } catch {
        /* The same account's cached character remains available offline. */
      } finally {
        if (request === generation) busy.value = false
      }
    },
    { immediate: true, flush: 'sync' },
  )
  function cacheLocal(id, value) {
    try {
      localStorage.setItem(cache(id), JSON.stringify(value))
    } catch {
      /* Storage is optional. */
    }
  }
  async function save(draft) {
    const id = account.value,
      request = generation
    if (!id || busy.value) return false
    busy.value = true
    try {
      const next = normalizeAppearance(draft)
      await userPrefApi.save(pref, JSON.stringify(next))
      if (generation !== request) return false
      appearance.value = next
      cacheLocal(id, next)
      return true
    } finally {
      if (generation === request) busy.value = false
    }
  }
  const tiles = computed(() =>
    slotRows.value.map((slot) => ({
      ...slot,
      item: slot.gear?.name,
      artCode: slot.gear?.code || slot.tool?.code,
      quality: slot.gear?.quality,
      enhance: slot.gear?.enhance ?? slot.tool?.enhance,
    })),
  )
  provide(characterKey, { appearance, account, tiles, busy, save, skillName })
}

const presets = { male: { hair: 'bun', shape: 'classic' }, female: { hair: 'braid', shape: 'oval' } }
export function changeFeature(draft, field, value) {
  if (field === 'gender') {
    for (const key of Object.keys(presets[value])) {
      if (draft[key] === presets[draft.gender][key]) draft[key] = presets[value][key]
    }
  }
  draft[field] = value
}
