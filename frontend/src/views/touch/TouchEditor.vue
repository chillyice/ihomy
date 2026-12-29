<template>
  <div class="tt-head tt-edit-head">
    <router-link class="tt-link" :to="back">‹ {{ t('back') }}</router-link>
    <h1>{{ t(edit ? 'edit' : 'new') }}</h1>
    <button
      v-if="ready && card.targets.length"
      type="submit"
      form="tt-form"
      class="tt-btn tt-primary tt-head-save"
      :disabled="saving || problem === 'conflicts'"
    >
      {{ t('save') }}
    </button>
  </div>
  <div v-if="loadError" class="card tt-notice" role="status">
    <p>{{ t(loadError) }}</p>
    <button class="tt-btn" @click="load">{{ t('retry') }}</button>
  </div>
  <p v-else-if="!ready" role="status">{{ t('loading') }}</p>
  <form v-else id="tt-form" class="tt-split tt-editor" :class="{ 'tt-choose-first': !card.targets.length }" @submit.prevent="save">
    <div v-if="card.targets.length" class="tt-stack">
      <TouchCover :card="card" />
      <section class="card tt-panel tt-edit-info">
        <label class="tt-field"
          >{{ t('name') }}
          <el-input v-model="card.title" maxlength="64" :placeholder="t('nameHint')" :aria-label="t('name')" size="large" />
        </label>
        <details ref="notePanel" class="tt-appearance tt-note-editor">
          <summary>{{ t(needNote ? 'note' : 'optionalNote') }}</summary>
          <el-input
            v-model="card.note"
            type="textarea"
            :rows="2"
            maxlength="480"
            show-word-limit
            :placeholder="t('noteHint')"
            :aria-label="t('note')"
          />
        </details>
        <details class="tt-appearance">
          <summary>{{ t('appearance') }}</summary>
          <div class="tt-row">
            <button
              v-for="n in 6"
              :key="n"
              type="button"
              class="tt-swatch"
              :aria-pressed="card.theme === n - 1"
              :data-palette="n - 1"
              :aria-label="t('color') + ' ' + n"
              @click="card.theme = n - 1"
            >
              <el-icon v-if="card.theme === n - 1"><Check /></el-icon>
            </button>
          </div>
          <label class="tt-field"
            >{{ t('icon') }}
            <el-input v-model="card.glyph" :placeholder="t('customIcon')" :aria-label="t('icon')" maxlength="8" size="large" />
          </label>
        </details>
      </section>
    </div>
    <div class="tt-stack">
      <section class="card tt-panel">
        <h2 class="section-label">
          {{ t(card.targets.length ? 'chosen' : 'choose')
          }}<template v-if="card.targets.length"> · {{ card.targets.length }} / 12</template>
        </h2>
        <TouchKinds v-if="!card.targets.length" @choose="choose" />
        <article v-for="(row, n) in card.targets" :key="n" class="tt-entry">
          <div class="tt-row">
            <span class="tt-icon" aria-hidden="true">{{ symbols[row.ref.kind] }}</span>
            <strong class="tt-grow">{{ row.content ? row.content.title || t(row.ref.kind) : t('missing') }}</strong>
            <button type="button" class="tt-link tt-danger" @click="removeEntry(card, n)">{{ t('remove') }}</button>
          </div>
          <label v-if="kinds[row.ref.kind].length > 1" class="tt-row">
            <span class="tt-muted">{{ t('actions') }}</span>
            <select v-model="row.ref.action" class="tt-select" :aria-label="t('actions')">
              <option v-for="action in kinds[row.ref.kind]" :key="action" :value="action">{{ t(action) }}</option>
            </select>
          </label>
          <div class="tt-row">
            <button
              v-if="row.content?.cover"
              type="button"
              class="tt-link"
              :aria-pressed="n === card.coverIndex"
              @click="card.coverIndex = card.coverIndex === n ? -1 : n"
            >
              {{ t(n === card.coverIndex ? 'clearCover' : 'cover') }}
            </button>
            <button v-if="n > 0" type="button" class="tt-link" @click="reorder(card, n, -1)">{{ t('up') }}</button>
            <button v-if="n < card.targets.length - 1" type="button" class="tt-link" @click="reorder(card, n, 1)">{{ t('down') }}</button>
          </div>
        </article>
        <button v-if="card.targets.length && card.targets.length < 12" type="button" class="tt-btn tt-wide" @click="openPicker()">
          <el-icon><Plus /></el-icon>{{ t('add') }}
        </button>
        <p v-if="card.targets.length" class="tt-muted">{{ t(edit ? 'savedHelp' : 'linkHint') }}</p>
      </section>
      <div v-if="card.targets.length" class="tt-submit">
        <p v-if="problem" role="alert" class="tt-feedback">{{ t(problem) }}</p>
        <button v-if="problem === 'conflicts'" class="tt-btn" type="button" @click="reload">{{ t('refresh') }}</button>
        <button class="tt-btn tt-primary tt-wide" :disabled="saving || problem === 'conflicts'">{{ t('save') }}</button>
      </div>
    </div>
  </form>
  <el-dialog v-model="picker" class="dialog-md tt-picker" append-to-body :title="t('choose')" @closed="closePicker">
    <div class="tt-stack">
      <TouchKinds v-if="!kind" @choose="choose" />
      <template v-else>
        <div class="tt-row">
          <button class="tt-link" @click="openPicker()">‹ {{ t('back') }}</button>
          <strong>{{ symbols[kind] }} {{ t(kind) }}</strong>
        </div>
        <form class="tt-search" @submit.prevent="search()">
          <el-input
            v-model="term"
            :placeholder="t('searchKind')"
            maxlength="80"
            size="large"
            clearable
            :aria-label="t('searchKind')"
            @clear="search()"
          />
          <button class="tt-btn" :aria-label="t('searchBtn')">
            <el-icon><Search /></el-icon>
          </button>
        </form>
        <div class="tt-options">
          <button v-for="choice in choices" :key="choice.id" class="tt-target" @click="add(choice)">
            <span class="tt-grow">
              <strong>{{ choice.title }}</strong>
              <span v-if="choice.detail && !['VIDEO', 'MEDIA', 'RECIPE'].includes(kind)" class="tt-muted">{{ choice.detail }}</span>
            </span>
            <span>{{ t('select') }}</span>
          </button>
          <p v-if="loading" role="status">{{ t('loading') }}</p>
          <button v-else-if="err" class="tt-btn" @click="search()">{{ t('retry') }}</button>
          <p v-else-if="!choices.length" role="status">{{ t(kind === 'MEDIA' ? 'noMedia' : 'empty') }}</p>
          <button v-if="before && !loading" class="tt-btn" @click="search(true)">{{ t('more') }}</button>
        </div>
      </template>
    </div>
  </el-dialog>
</template>
<script setup>
import { computed, ref, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { ElMessageBox, ElMessage } from 'element-plus'
import { Check, Plus, Search } from '@element-plus/icons-vue'
import { touchApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useTouchText } from './messages'
import { normalizeId, symbols, kinds, dynamic, resources, bindingEntry, removeEntry, reorder, draftFrom, validCode, validId } from './model'
import TouchCover from './TouchCover.vue'
import TouchKinds from './TouchKinds.vue'
const { t } = useTouchText(),
  route = useRoute(),
  router = useRouter()
const familyId = useUserStore().userInfo.familyId
const edit = validCode(route.query.edit) ? route.query.edit : null
const back = edit ? { path: '/touch', query: { tag: edit } } : '/touch'
const all = [...resources, ...dynamic]
const card = ref({ title: '', note: '', theme: 0, glyph: '', coverIndex: -1, targets: [], enabled: true })
const notePanel = ref(null)
const needNote = computed(() => card.value.targets.some(({ ref }) => ref.kind === 'MESSAGE'))
watch(
  [notePanel, needNote],
  ([panel, required]) => {
    if (panel && (required || card.value.note)) panel.open = true
  },
  { flush: 'post' },
)
const ready = ref(false),
  saving = ref(false),
  loadError = ref(''),
  problem = ref('')
const picker = ref(false),
  kind = ref(''),
  loading = ref(false),
  err = ref(false),
  term = ref(''),
  choices = ref([]),
  before = ref(null)
let original = '',
  active = true,
  seq = 0,
  last = ''
function closePicker() {
  seq++
  choices.value = []
  kind.value = ''
  loading.value = false
}
function openPicker() {
  closePicker()
  picker.value = true
}
function choose(k) {
  if (dynamic.includes(k)) {
    add({ kind: k, id: null, title: '' })
    return
  }
  kind.value = k
  term.value = ''
  picker.value = true
  search()
}
async function search(more = false) {
  const n = ++seq,
    query = more ? last : term.value.trim()
  if (!more) {
    before.value = null
    choices.value = []
  }
  loading.value = true
  err.value = false
  try {
    const page = await touchApi.choices(kind.value, query, more ? before.value : null)
    if (seq !== n) return
    choices.value = more ? [...choices.value, ...page.rows] : page.rows
    before.value = page.before
    last = query
  } catch {
    if (n === seq) err.value = true
  } finally {
    if (seq === n) loading.value = false
  }
}
function add(choice) {
  const row = bindingEntry(choice),
    value = card.value
  const actions = kinds[choice.kind]
  const available = actions.find(
    (a) => !value.targets.some(({ ref }) => ref.kind === row.ref.kind && ref.id === row.ref.id && ref.action === a),
  )
  if (!available) return ElMessage.info(t('duplicate'))
  if (value.targets.length >= 12) return ElMessage.info(t('max'))
  row.ref.action = available
  if (!value.title.trim()) value.title = (choice.title || t(choice.kind)).slice(0, 64)
  if (!value.targets.length && !value.glyph) value.glyph = symbols[choice.kind]
  if (!value.targets.length && choice.cover) value.coverIndex = 0
  value.targets.push(row)
  picker.value = false
  problem.value = ''
}
async function load() {
  ready.value = false
  loadError.value = ''
  problem.value = ''
  try {
    if (edit) {
      const loaded = await touchApi.manage(edit)
      if (!active) return
      if (!loaded.targets.length) loaded.enabled = true
      card.value = loaded
    }
    const { kind: k } = route.query
    const id = normalizeId(k, route.query.id)
    if (!edit && k) {
      if (!all.includes(k)) throw Error()
      if (id != null) {
        if (!resources.includes(k) || !validId(k, id)) throw Error()
        const choice = await touchApi.choice(k, id)
        if (!active) return
        add(choice)
      } else choose(k)
    }
    original = JSON.stringify(card.value)
    ready.value = true
  } catch (e) {
    loadError.value = e.code === 404 ? 'unavailable' : 'failed'
  }
}
const dirty = computed(() => ready.value && JSON.stringify(card.value) !== original)
async function leave() {
  if (!dirty.value) return true
  return ElMessageBox.confirm(t('confirmDiscard'), { confirmButtonText: t('confirm'), cancelButtonText: t('cancel') })
    .then(() => true)
    .catch(() => false)
}
async function reload() {
  if (await leave()) load()
}
watch(problem, async (issue) => {
  if (!issue) return
  await nextTick()
  if (active) document.querySelector('.tt-submit [role=alert]')?.scrollIntoView({ block: 'center' })
})
async function save() {
  if (saving.value || !active) return
  const value = card.value
  if (!value.title.trim() || !value.targets.length) {
    problem.value = 'required'
    return
  }
  if (!value.note.trim() && needNote.value) {
    if (notePanel.value) {
      notePanel.value.open = true
      notePanel.value.querySelector('textarea')?.focus()
    }
    problem.value = 'messageRequired'
    return
  }
  if (value.targets.some((row) => !row.content)) {
    problem.value = 'stale'
    return
  }
  const draft = draftFrom(value, familyId)
  if (new Set(draft.targets.map((r) => JSON.stringify(r))).size !== draft.targets.length) {
    problem.value = 'duplicate'
    return
  }
  saving.value = true
  problem.value = ''
  try {
    const saved = await touchApi.save(draft)
    if (!active) return
    ready.value = false
    await router.replace({ path: '/touch', query: { tag: saved.code, saved: '1' } })
  } catch (e) {
    problem.value = e.code === 409 ? 'conflicts' : e.code === 404 ? 'stale' : 'failed'
  } finally {
    saving.value = false
  }
}
onBeforeRouteLeave(leave)
onBeforeRouteUpdate(leave)
onMounted(load)
onBeforeUnmount(() => {
  active = false
  seq++
})
</script>
