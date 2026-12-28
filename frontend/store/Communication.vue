<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ profile: Object, peer: Number, busy: Boolean, restore: Boolean })
const emit = defineEmits(['change'])
const { t } = useI18n({ useScope: 'global' })
const choices = computed(() =>
  ['DM_DENY', 'CALL_DENY', 'ROOM_HIDE']
    .map((kind) => ({
      kind,
      active: props.profile.cases.some(
        (e) => e.actorId === props.profile.userId && e.subjectId === props.peer && e.kind === kind && e.state === 'ACTIVE',
      ),
    }))
    .filter((c) => !props.restore || c.active),
)
function update({ kind, active }) {
  emit('change', kind, props.peer, [active ? 'OFF' : 'ON', props.profile.userId, props.profile.familyId].join(':'))
}
</script>
<template>
  <div v-if="choices.length">
    <p class="privacy-note">{{ t('store.commScope') }} · #{{ peer }}</p>
    <el-space wrap>
      <el-button
        v-for="c in choices"
        :key="c.kind"
        :disabled="busy"
        :type="c.active ? 'primary' : 'default'"
        plain
        :aria-pressed="c.active"
        @click="update(c)"
        >{{ t('store.' + (c.active ? 'undo' : '') + c.kind) }}</el-button
      >
    </el-space>
  </div>
</template>
