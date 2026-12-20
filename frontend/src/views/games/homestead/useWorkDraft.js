import { computed, ref } from 'vue'
import { digitsOnly } from '@/utils/games/homesteadTimes'

/** 只绑定打开时选中的一笔。换位按 ID 跟随，完成后不能把编辑动作落到同名下一笔上。 */
export function useWorkDraft(chosen, readQueue) {
  const entryId = ref('')
  const input = ref(null)
  const outfit = ref(null)
  const adding = ref(false)
  const matching = computed(() =>
    readQueue().filter((job) => job.entryId && job.action === chosen.value && !job.foodOrder && !job.battle && !job.service),
  )
  const editing = computed(() => matching.value.find((job) => job.entryId === entryId.value))
  const expired = computed(() => !!entryId.value && !editing.value)
  const existing = computed(() => editing.value || matching.value[0])
  const appendOnly = computed(() => !entryId.value && (adding.value || !!existing.value))
  const remaining = computed(() => (editing.value?.times ? Math.max(0, editing.value.times - editing.value.done) : 0))
  const runTimes = computed({
    get: () => input.value ?? (remaining.value ? String(remaining.value) : ''),
    set: (value) => {
      input.value = digitsOnly(value)
    },
  })
  const runTimesValue = computed(() => Number(runTimes.value) || 0)
  const dirty = computed(() => !!editing.value && input.value !== null && runTimesValue.value !== remaining.value)
  // 当前工作以实际穿戴为准。排队中的工作轮到时才套用预设。
  const loadoutIndex = computed({
    get: () => (editing.value ? (editing.value.current ? null : (editing.value.loadout ?? null)) : outfit.value),
    set: (index) => {
      outfit.value = index
    },
  })
  function edit(job) {
    entryId.value = job.entryId
    adding.value = false
    input.value = null
    outfit.value = null
  }
  function another() {
    entryId.value = ''
    adding.value = true
    input.value = null
    outfit.value = null
  }
  function begin(code, runs = 0, index = null, saved = null) {
    chosen.value = code
    const job = matching.value[0]
    entryId.value = saved ? saved.entryId : !runs && !index && job ? job.entryId : ''
    adding.value = saved ? !!saved.adding : !!job && !entryId.value
    input.value = saved ? saved.input : runs > 0 ? String(Math.min(9999, Math.floor(runs))) : null
    outfit.value = index
  }
  function snapshot() {
    return { entryId: entryId.value, adding: adding.value, input: input.value }
  }
  function reset() {
    input.value = null
  }
  return {
    editing,
    expired,
    existing,
    appendOnly,
    remaining,
    runTimes,
    runTimesValue,
    dirty,
    loadoutIndex,
    edit,
    another,
    begin,
    snapshot,
    reset,
  }
}
