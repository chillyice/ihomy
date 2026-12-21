<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Calendar, Picture, Timer, User, Refresh, ArrowLeft } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { photoBatch, photoProgress, clearPhotoProgress, uploadPhotos } from '@/utils/sharePhotos'
import { photoApi, storeApi, taskApi } from '@/api'
import { assetUrl } from '@/utils/assetUrl'
import { snapshot, version } from './policy'
import * as device from './native'
import { useAgreement } from '@/components/privacy/useAgreement'
import AgreementDialog from '@/components/privacy/AgreementDialog.vue'
import Login from './Login.vue'
import Policy from './Policy.vue'
import Safety from './Safety.vue'
import Review from './Review.vue'
const reviewing = ref(false),
  pairCode = ref('')
async function showCode() {
  pairCode.value = await storeApi.code()
}
function leaveReview() {
  reviewing.value = false
  refresh()
}

const { t } = useI18n(),
  user = useUserStore(),
  route = useRoute(),
  router = useRouter()
const gate = useAgreement(user)
const tabs = { home: Calendar, album: Picture, timer: Timer, settings: User }
const profile = ref(null),
  data = ref({}),
  prefs = ref({}),
  busy = ref(false),
  notice = ref(''),
  failed = ref(false)
const task = ref(''),
  albumName = ref(''),
  visibility = ref('PRIVATE'),
  selected = ref(null),
  photos = ref([]),
  incoming = ref(null),
  files = ref([])
const agreed = ref(false),
  adult = ref(false),
  minutes = ref(10),
  now = ref(Date.now())
const screen = computed(() => route.name),
  info = computed(() => user.userInfo)
const scope = computed(() => (user.isLoggedIn && info.value ? info.value.id + ':' + info.value.familyId : ''))
const family = computed(() => profile.value?.families.find((f) => f.id === info.value?.familyId)?.name)
const remaining = computed(() => Math.max(0, Math.ceil(((prefs.value.until || 0) - now.value) / 1000)))
const digits = computed(() => [Math.floor(remaining.value / 60), remaining.value % 60].map((n) => String(n).padStart(2, '0')).join(':'))
let interval
function reset() {
  reviewing.value = false
  pairCode.value = ''
  profile.value = null
  data.value = {}
  photos.value = []
  selected.value = null
  incoming.value = null
  files.value = []
  prefs.value = {}
  task.value = ''
  albumName.value = ''
  agreed.value = false
  adult.value = false
  notice.value = ''
  failed.value = false
}
async function run(fn) {
  if (busy.value) return
  busy.value = true
  notice.value = ''
  try {
    await fn()
  } catch (e) {
    notice.value = t(e.message?.startsWith('device.') ? e.message : 'store.retry')
  } finally {
    busy.value = false
  }
}
function save() {
  if (scope.value) localStorage.setItem('store.' + scope.value, JSON.stringify(prefs.value))
}
async function sync() {
  const id = scope.value
  await device.setScope(id, prefs.value)
  if (id !== scope.value) return
  if (prefs.value.widgets) await device.syncSnapshot(id, snapshot(data.value.items || [], t))
  if (id !== scope.value) return
  const p = prefs.value.share ? await device.pending(id) : null
  if (id !== scope.value) return
  incoming.value = p
  if (p) {
    files.value = []
    await router.replace('/album')
  }
}
async function clearNative() {
  await Promise.allSettled([device.setScope('', {}), device.timer(0, false, '')])
}
async function reload() {
  if (gate.locked || !user.isLoggedIn || user.mustChangePassword) return
  const id = scope.value
  failed.value = false
  try {
    const p = await storeApi.profile()
    if (!id || id !== scope.value) return
    if (p.version !== version) throw new Error('version')
    profile.value = p
    if (!p.open) {
      data.value = {}
      incoming.value = null
      photos.value = []
      selected.value = null
      files.value = []
      await clearNative()
      return
    }
    const home = await storeApi.home()
    if (id !== scope.value) return
    data.value = home
    selected.value = null
    photos.value = []
    files.value = []
    prefs.value = JSON.parse(localStorage.getItem('store.' + id) || '{}')
    if (!prefs.value.until || prefs.value.until <= Date.now()) {
      prefs.value.until = 0
      save()
      await device.timer(0, false, '').catch(() => {})
    }
    if (screen.value === 'Login') await router.replace('/home')
    await sync()
  } catch {
    if (id === scope.value) {
      reset()
      failed.value = true
    }
  }
}
function refresh() {
  return run(reload)
}
async function signOut() {
  localStorage.removeItem('store.' + scope.value)
  reset()
  user.logout()
  await router.replace('/login')
}
watch(
  scope,
  (id, prev) => {
    if (prev && prev !== id) {
      reset()
      void clearNative()
    }
  },
  { flush: 'sync' },
)
async function act(action, target, note, password) {
  await run(async () => {
    await storeApi.act(action, target, note, password)
    if (action === 'REVOKE') {
      await signOut()
      return
    }
    await reload()
    if (!failed.value) notice.value = t('store.saved')
  })
}
async function switchTo(id) {
  await clearNative()
  await user.switchFamily(id)
  await reload()
}
async function updatePref(key, checked) {
  prefs.value[key] = checked
  save()
  if (key === 'notify' && remaining.value) await device.timer(prefs.value.until, checked, t('store.timeUp'))
  else await sync()
}
async function clock(start) {
  prefs.value.until = start ? Date.now() + minutes.value * 60000 : 0
  save()
  now.value = Date.now()
  const active = await device.timer(prefs.value.until, prefs.value.notify, t('store.timeUp'))
  if (start && !active) notice.value = t('store.limited')
}
async function openAlbum(a) {
  const id = scope.value
  const result = await storeApi.photos(a.id)
  if (scope.value !== id) return
  selected.value = a
  photos.value = result
  files.value = []
}
const strip = ref(false),
  savedCount = ref(0),
  pickedAt = ref(0)
function pickImages(list) {
  if (busy.value || incoming.value) return
  files.value = Array.from(list)
  pickedAt.value = Date.now()
  savedCount.value = 0
}
watch(
  () => [incoming.value?.receivedAt, selected.value?.id, scope.value],
  () => {
    const old = photoProgress(scope.value, incoming.value?.receivedAt)
    savedCount.value = old?.album === selected.value?.id ? old?.done || 0 : 0
    strip.value = old?.strip || false
  },
)
async function upload() {
  const id = scope.value,
    a = selected.value
  if (!a || !window.confirm(family.value + ' · ' + t('store.send', { name: a.name }) + ' · ' + t('store.' + a.visibility))) return
  const received = incoming.value?.receivedAt
  const batch = received ? await device.readInbox(id, received) : files.value
  if (!batch.length || id !== scope.value || batch.length > 10 || batch.some((f) => !f.type.startsWith('image/'))) throw new Error('files')
  const at = received || pickedAt.value
  const state = photoBatch(id, at, a.id, strip.value)
  const valid = () => id === scope.value && selected.value?.id === a.id && (incoming.value?.receivedAt || pickedAt.value) === at
  await uploadPhotos({
    state,
    items: batch,
    read: (f) => f,
    valid,
    upload: photoApi.upload,
    progress: (n) => {
      savedCount.value = n
    },
  })
  if (!valid()) return
  clearPhotoProgress(id, at)
  if (received && (await device.pending(id))?.receivedAt === received) await device.discard(received)
  incoming.value = null
  files.value = []
  await openAlbum(a)
  notice.value = t('store.saved')
}
async function addAlbum() {
  const a = await storeApi.createAlbum({ name: albumName.value, visibility: visibility.value })
  albumName.value = ''
  await reload()
  const match = data.value.albums?.find((v) => v.id === a.id)
  if (match) await openAlbum(match)
}
async function doTask(action, id) {
  if (action === 'add') {
    await taskApi.create({ title: task.value, rewardType: 'POINTS', rewardPoints: 0 })
    task.value = ''
  } else await taskApi[action](id)
  await reload()
}
function taskAction(row) {
  if (row.status === 'OPEN') return row.createdBy === info.value.id ? 'cancel' : 'claim'
  if (row.status === 'IN_PROGRESS' && row.assigneeId === info.value.id) return 'finish'
  if (row.status === 'REVIEW' && row.createdBy === info.value.id) return 'confirm'
  return ''
}
watch(
  () => !gate.locked && user.isLoggedIn && !user.mustChangePassword && !!info.value,
  (ready) => {
    if (ready) refresh()
  },
)
function edgeBack() {
  if (busy.value || !user.isLoggedIn) return
  if (reviewing.value) leaveReview()
  else if (screen.value === 'safety') router.replace('/settings')
  else if (screen.value === 'album' && selected.value) closeAlbum()
  else if (profile.value?.open && screen.value !== 'home') router.replace('/home')
}
onMounted(async () => {
  window.addEventListener('ihomy:edge-back', edgeBack)
  interval = setInterval(() => {
    now.value = Date.now()
    if (prefs.value.until && remaining.value === 0) {
      prefs.value.until = 0
      save()
      notice.value = t('store.timeUp')
      device.timer(0, false, '').catch(() => {})
    }
  }, 1000)
  await user.ensureUserInfo()
  if (user.isLoggedIn) await refresh()
  else await clearNative()
  await device.listen((path) => router.replace(path), refresh)
})
onUnmounted(() => {
  clearInterval(interval)
  window.removeEventListener('ihomy:edge-back', edgeBack)
})
watch(screen, () => {
  notice.value = ''
  window.scrollTo(0, 0)
})
function closeAlbum() {
  selected.value = null
  files.value = []
}
</script>
<template>
  <AgreementDialog v-if="gate.locked" :gate="gate" @leave="signOut" />
  <main v-else>
    <header>
      <button v-if="screen === 'safety'" :aria-label="t('store.settings')" @click="router.replace('/settings')"><ArrowLeft /></button>
      <img :src="'/app-icons/window-dark/icon-96.png'" alt="ihomy" /><strong>ihomy</strong>
      <span>{{ family }}</span>
      <button v-if="user.isLoggedIn && !user.mustChangePassword" :disabled="busy" :aria-label="t('store.refresh')" @click="refresh">
        <Refresh />
      </button>
    </header>
    <Login v-if="!user.isLoggedIn || user.mustChangePassword" />
    <section v-else-if="failed" class="panel stack">
      <p>{{ t('store.offline') }}</p>
      <button @click="refresh">{{ t('store.refresh') }}</button><button @click="signOut">{{ t('store.logout') }}</button>
    </section>
    <template v-else-if="profile">
      <fieldset :disabled="busy">
        <p v-if="notice" role="status">{{ notice }}</p>
        <Review v-if="reviewing && profile.operator" :user="info" @close="leaveReview" />
        <Safety v-else-if="screen === 'safety'" :profile="profile" :user="info" @act="act" @reload="refresh" />
        <template v-else-if="!profile.open || screen === 'settings'">
          <h1>{{ info.nickname || info.username }}</h1>
          <button v-if="profile.operator" class="primary review-button" @click="reviewing = true">{{ t('store.inbox') }} ›</button>
          <section v-if="!profile.consent" class="panel stack">
            <Policy />
            <label><input type="checkbox" v-model="agreed" />{{ t('agreement.family') }}</label>
            <label v-if="profile.verified && !profile.minor"><input type="checkbox" v-model="adult" />{{ t('store.adult') }}</label>
            <button
              class="primary"
              :disabled="!agreed || (profile.verified && !profile.minor && !adult)"
              @click="act('CONSENT', undefined, version)"
            >
              {{ t('agreement.enable') }}
            </button>
          </section>
          <section v-else-if="profile.suspended" class="panel">
            <p>{{ t('store.suspended') }}</p>
          </section>
          <section v-else-if="!profile.verified" class="panel stack">
            <h2>{{ t('store.age') }}</h2>
            <p v-if="profile.cases.some((e) => e.kind === 'AGE' && e.state === 'PENDING')">{{ t('store.waitingReview') }}</p>
            <div v-else class="row">
              <button v-for="k in ['ADULT', 'MINOR']" :key="k" @click="act('AGE', undefined, k)">{{ t('store.' + k) }}</button>
            </div>
          </section>
          <section v-else-if="!profile.open" class="panel stack">
            <p>{{ t('store.waiting') }}</p>
            <template v-if="profile.minor">
              <p>{{ t('store.pairing') }}</p>
              <strong class="pair-code" v-if="pairCode">{{ pairCode }}</strong>
              <button @click="run(showCode)">{{ t('store.issue') }}</button>
            </template>
          </section>
          <section class="panel stack" v-if="profile.open">
            <h2>{{ t('store.permissions') }}</h2>
            <label v-for="k in ['widgets', 'share', 'notify']" :key="k"
              ><input type="checkbox" :checked="prefs[k]" @change="run(() => updatePref(k, $event.target.checked))" />{{
                t('store.' + k)
              }}</label
            >
            <button @click="run(device.settings)">{{ t('store.ios') }}</button>
          </section>
          <section class="panel stack">
            <Policy v-if="profile.consent" />
            <details v-if="profile.families.length > 1">
              <summary>{{ t('store.switch') }}</summary>
              <button v-for="f in profile.families" :key="f.id" :disabled="f.id === info.familyId" @click="run(() => switchTo(f.id))">
                {{ f.name }}
              </button>
            </details>
            <button @click="router.replace('/safety')">{{ t('store.safety') }} · {{ t('store.DELETION') }}</button>
            <button v-if="profile.consent" class="danger" @click="act('REVOKE')">{{ t('store.revoke') }}</button>
            <button @click="signOut">{{ t('store.logout') }}</button>
          </section>
        </template>
        <template v-else-if="screen === 'album'">
          <h1>{{ t('store.album') }}</h1>
          <section class="panel stack" v-if="incoming">
            <strong>{{ t('store.incoming', { n: incoming.files.length }) }}</strong
            ><button
              @click="
                run(async () => {
                  await device.discard(incoming?.receivedAt)
                  incoming = null
                })
              "
            >
              {{ t('store.discard') }}
            </button>
          </section>
          <section
            class="panel stack"
            v-if="selected"
            @dragover.prevent
            @drop.prevent="pickImages($event.dataTransfer.files)"
            @keydown.meta.enter.prevent="run(upload)"
            @keydown.ctrl.enter.prevent="run(upload)"
          >
            <button @click="closeAlbum">‹ {{ t('store.album') }}</button>
            <h2>{{ selected.name }} · {{ t('store.' + selected.visibility) }}</h2>
            <label v-if="!incoming" class="stack"
              >{{ t('store.photos')
              }}<input type="file" accept="image/*" multiple :disabled="busy" @change="pickImages($event.target.files)"
            /></label>
            <label v-if="files.length || incoming"
              ><input v-model="strip" type="checkbox" :disabled="busy || savedCount > 0" />{{ t('device.strip') }}</label
            >
            <span v-if="savedCount" role="status">{{
              t('device.progress', { done: savedCount, total: incoming?.files.length || files.length })
            }}</span>
            <button v-if="files.length || incoming" class="primary" :disabled="busy" @click="run(upload)">
              {{ t('store.send', { name: selected.name }) }}
            </button>
            <div class="photos"><img v-for="p in photos" :key="p.id" :src="assetUrl(p.url)" loading="lazy" :alt="t('store.photo')" /></div>
            <p v-if="!photos.length">{{ t('store.emptyPhotos') }}</p>
          </section>
          <template v-else>
            <section class="panel stack">
              <p v-if="!data.albums?.length">{{ t('store.emptyAlbum') }}</p>
              <button v-for="a in data.albums" :key="a.id" class="row" @click="run(() => openAlbum(a))">
                <strong>{{ a.name }}</strong
                ><small>{{ t('store.' + a.visibility) }} ›</small>
              </button>
            </section>
            <form class="panel stack" @submit.prevent="run(addAlbum)">
              <input v-model.trim="albumName" required maxlength="60" :placeholder="t('store.name')" />
              <div class="row">
                <select v-model="visibility" :aria-label="t('store.album')">
                  <option v-for="k in ['PRIVATE', 'FAMILY']" :key="k" :value="k">{{ t('store.' + k) }}</option></select
                ><button class="primary">{{ t('store.add') }}</button>
              </div>
            </form>
          </template>
        </template>
        <template v-else-if="screen === 'timer'">
          <h1>{{ t('store.timer') }}</h1>
          <section class="panel stack">
            <output>{{ remaining ? digits : String(minutes).padStart(2, '0') + ':00' }}</output>
            <div v-if="!remaining" class="row">
              <button v-for="n in [5, 10, 25]" :key="n" :aria-pressed="minutes === n" @click="minutes = n">
                {{ t('store.minutes', { n }) }}
              </button>
            </div>
            <label
              ><input type="checkbox" :checked="prefs.notify" @change="run(() => updatePref('notify', $event.target.checked))" />{{
                t('store.notify')
              }}</label
            >
            <button class="primary" @click="run(() => clock(!remaining))">{{ t(remaining ? 'store.stop' : 'store.start') }}</button>
            <p>{{ t('store.hint') }}</p>
          </section>
        </template>
        <template v-else>
          <h1>{{ t('store.home') }}</h1>
          <section class="panel">
            <h2>{{ t('store.today') }}</h2>
            <p v-if="!data.items?.length">{{ t('store.empty') }}</p>
            <div v-for="i in data.items" :key="i.key" class="event">
              <time
                >{{ i.date.slice(5) }}<small>{{ i.time?.slice(0, 5) }}</small></time
              >
              <div>
                <small>{{ t('store.' + i.kind) }}</small
                ><strong>{{ i.title }}</strong>
              </div>
            </div>
          </section>
          <section class="panel stack">
            <h2>{{ t('store.TASK') }}</h2>
            <form class="row" @submit.prevent="run(() => doTask('add'))">
              <input v-model.trim="task" required maxlength="100" :placeholder="t('store.title')" /><button class="primary">
                {{ t('store.add') }}
              </button>
            </form>
            <div v-for="row in data.tasks?.filter((r) => r.status !== 'CANCELLED')" :key="row.id" class="row">
              <span>{{ row.title }}</span
              ><button v-if="taskAction(row)" @click="run(() => doTask(taskAction(row), row.id))">
                {{ t('store.' + taskAction(row)) }}</button
              ><small v-else-if="row.status === 'DONE'">{{ t('store.done') }}</small>
            </div>
          </section>
        </template>
      </fieldset>
      <nav v-if="profile.open && !reviewing">
        <button
          v-for="(icon, name) in tabs"
          :key="name"
          :aria-current="screen === name ? 'page' : undefined"
          @click="router.replace('/' + name)"
        >
          <component :is="icon" />{{ t('store.' + name) }}
        </button>
      </nav>
    </template>
  </main>
</template>
