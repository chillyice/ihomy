<script setup>
import { ref, onMounted, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
import { confirmAction } from './confirm'
import { ArrowRight, Refresh } from '@element-plus/icons-vue'
import './privacy.css'
const props = defineProps({ user: Object, embedded: Boolean })
const emit = defineEmits(['close'])
const { t } = useI18n()
const decisions = {
  REPORT: ['RESOLVED', 'DISMISSED', 'SUSPENDED'],
  APPEAL: ['RESTORED', 'UPHELD'],
  AGE: ['ADULT', 'MINOR', 'DECLINED'],
  GUARDIAN: ['APPROVED', 'DECLINED'],
  DELETION: ['DECLINED', 'ERASE'],
  RECOVERY: ['RESTORED'],
}
const rows = ref([]),
  busy = ref(false),
  more = ref(false),
  issue = ref(false),
  selected = ref(),
  choice = ref(''),
  reason = ref(''),
  password = ref(''),
  successor = ref('')
const choices = computed(() => decisions[selected.value?.kind] || [])
async function load(append = false) {
  if (busy.value) return
  busy.value = true
  issue.value = false
  try {
    const page = await storeApi.inbox(append ? rows.value[rows.value.length - 1]?.id : 0)
    rows.value = append ? rows.value.concat(page) : page
    more.value = page.length === 50
  } catch {
    issue.value = true
  } finally {
    busy.value = false
  }
}
function select(item) {
  selected.value = item
  choice.value = ''
  password.value = ''
  reason.value = ''
  successor.value = ''
  issue.value = false
}
async function submit() {
  const row = selected.value
  if (!row || busy.value || !(await confirmAction(t, t('store.decision')))) return
  busy.value = true
  issue.value = false
  try {
    if (row.state === 'RETRY') await storeApi.retry(row.id)
    else
      await storeApi.decision(row.id, {
        decision: choice.value,
        reason: reason.value,
        password: password.value || undefined,
        successor: successor.value || undefined,
      })
    select(null)
    busy.value = false
    await load()
  } catch {
    issue.value = true
  } finally {
    password.value = ''
    busy.value = false
  }
}
onMounted(() => load())
</script>
<template>
  <div class="privacy-pane">
    <div class="page-toolbar card privacy-line">
      <el-button v-if="!embedded" text @click="emit('close')">‹ {{ t('store.settings') }}</el-button>
      <div class="section-label">{{ t('store.inbox') }}</div>
      <div class="tb-right">
        <el-button plain :icon="Refresh" :loading="busy" @click="load()">{{ t('store.refresh') }}</el-button>
      </div>
    </div>
    <el-alert v-if="issue && !selected" :title="t('store.retry')" type="warning" show-icon :closable="false" />
    <section class="card settings-card">
      <div class="privacy-line">
        <div class="section-label">{{ t('store.pending') }}</div>
        <el-tag :type="rows.length ? 'warning' : 'info'">{{ rows.length }}{{ more ? '+' : '' }}</el-tag>
      </div>
      <el-empty v-if="!busy && !rows.length && !issue" :description="t('store.noCases')" :image-size="84" />
      <button
        v-for="r in rows"
        :key="r.id"
        type="button"
        class="review-request privacy-line privacy-item"
        :disabled="busy || r.actor === props.user.id || r.subject === props.user.id"
        @click="select(r)"
      >
        <span class="privacy-copy">
          <strong>{{ t('store.' + r.kind) }} · #{{ r.id }}</strong>
          <span class="privacy-note">{{ r.household }} · {{ r.applicant || '#' + r.actor }} {{ r.member ? '→ ' + r.member : '' }}</span>
          <span class="privacy-note">{{ String(r.createdAt).replace('T', ' ').slice(0, 16) }}</span>
        </span>
        <el-tag size="small" :type="r.overdue ? 'danger' : 'warning'">{{ t(r.overdue ? 'store.overdue' : 'store.' + r.state) }}</el-tag>
        <el-icon><ArrowRight /></el-icon>
      </button>
      <div v-if="more" class="privacy-actions">
        <el-button :loading="busy" @click="load(true)">{{ t('store.next') }}</el-button>
      </div>
    </section>
    <el-dialog
      :model-value="!!selected"
      class="dialog-md"
      :title="selected ? t('store.' + selected.kind) + ' · #' + selected.id : t('store.inbox')"
      append-to-body
      destroy-on-close
      :show-close="!busy"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      @close="select(null)"
    >
      <form v-if="selected" class="privacy-form" @submit.prevent="submit">
        <strong
          >{{ selected.household }} {{ selected.applicant }} #{{ selected.actor }}
          <span v-if="selected.subject">→ {{ selected.member }} #{{ selected.subject }}</span></strong
        >
        <p v-if="selected.kind === 'REPORT' && selected.contentRef" class="privacy-note">
          {{ t('store.' + selected.contentType) }} · #{{ selected.contentRef }}
        </p>
        <p v-if="selected.kind === 'REPORT' && selected.messageRef" class="privacy-note">
          {{ t(selected.messageChannel === 'DM' ? 'store.reportDM' : 'store.reportRoom') }} ·
          {{ t('store.reportReference', { id: selected.messageRef }) }}
        </p>
        <p v-if="selected.note" class="privacy-note">
          {{ ['AGE', 'REPORT'].includes(selected.kind) ? t('store.' + selected.note) : selected.note }}
        </p>
        <el-alert type="info" :closable="false" :title="t('store.reviewHint')" />
        <template v-if="selected.state !== 'RETRY'">
          <el-radio-group v-model="choice" :aria-label="t('store.decision')">
            <el-radio v-for="key in choices" :key="key" :value="key">{{ t('store.' + key) }}</el-radio>
          </el-radio-group>
          <el-input
            v-if="selected.kind === 'RECOVERY'"
            v-model.number="successor"
            type="number"
            min="1"
            required
            :placeholder="t('store.successor')"
            :aria-label="t('store.successor')"
          />
          <el-input
            v-model.trim="reason"
            type="textarea"
            maxlength="180"
            required
            :placeholder="t('store.reason')"
            :aria-label="t('store.reason')"
            :rows="3"
            show-word-limit
          />
          <el-input
            v-if="choice === 'ERASE' || selected.kind === 'RECOVERY'"
            v-model="password"
            type="password"
            required
            autocomplete="current-password"
            :aria-label="t('store.verify')"
            :placeholder="t('store.verify')"
          />
        </template>
        <el-alert v-if="issue" :title="t('store.retry')" type="warning" :closable="false" />
        <div class="privacy-actions">
          <el-button :disabled="busy" @click="select(null)">{{ t('store.cancel') }}</el-button>
          <el-button type="primary" native-type="submit" :loading="busy" :disabled="selected.state !== 'RETRY' && (!choice || !reason)">{{
            t(selected.state === 'RETRY' ? 'store.RETRY' : 'store.decision')
          }}</el-button>
        </div>
      </form>
    </el-dialog>
  </div>
</template>
<style scoped>
.review-request {
  width: 100%;
  text-align: start;
  font: inherit;
  color: inherit;
  cursor: pointer;
  background: transparent;
  border: none;
}
.review-request:not(:disabled):hover {
  background: var(--leaf-wash, var(--soft));
  color: var(--leaf-ink, var(--ink));
}
.review-request:disabled {
  opacity: 0.55;
  cursor: default;
}
.review-request .privacy-note {
  display: block;
}
</style>
