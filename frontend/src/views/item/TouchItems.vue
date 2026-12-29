<template>
  <el-dialog v-model="open" class="dialog-md" append-to-body :title="name" @closed="done">
    <div v-loading="busy" class="tap-items">
      <el-empty v-if="!busy && !rows.length" :description="$t('touch.empty')" />
      <article v-for="it in rows" :key="it.id">
        <div>
          <strong>{{ it.name }}</strong>
          <p v-if="it.quantity != null">{{ it.quantity }} {{ it.unit }}</p>
          <p v-if="it.position">{{ it.position }}</p>
          <p v-if="it.note">{{ it.note }}</p>
        </div>
        <el-button type="primary" plain size="large" @click="selectItem(it)">{{ $t('touch.locate') }}</el-button>
      </article>
    </div>
  </el-dialog>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { itemApi } from '@/api'
import { selectedItems } from '@/views/touch/model'
const emit = defineEmits(['locate'])
const { t } = useI18n()
const route = useRoute(),
  router = useRouter()
const name = ref(t('touch.box')),
  rows = ref([]),
  busy = ref(true),
  open = ref(true)
const box = route.query.box,
  id = route.query.itemId
let active = true,
  picked = null
onMounted(async () => {
  try {
    if (!/^[1-9]\d{0,18}$/.test(box || id)) return
    const [found, furniture] = await Promise.all([
      itemApi.list(box ? { furnitureId: box } : { itemId: id }),
      box ? itemApi.furnitures() : Promise.resolve([]),
    ])
    if (!active) return
    rows.value = selectedItems(found, box, id)
    name.value = (box ? furniture.find((f) => String(f.id) === box) : rows.value[0])?.name || t('touch.box')
  } catch {
    /* request reports errors */
  } finally {
    busy.value = false
  }
})
function selectItem(it) {
  picked = it
  open.value = false
}
function done() {
  if (!active) return
  if (picked) emit('locate', picked)
  const query = { ...route.query }
  delete query.itemId
  delete query.box
  delete query.tap
  router.replace({ path: '/item', query })
}
onBeforeUnmount(() => (active = false))
</script>
<style scoped>
.tap-items {
  min-height: 110px;
  max-height: 62dvh;
  overflow: auto;
}
.tap-items article {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 0;
  border-bottom: 1px solid var(--el-border-color-light);
  overflow-wrap: anywhere;
}
.tap-items strong {
  font-size: 1.05rem;
}
.tap-items p {
  margin: 4px 0 0;
}
</style>
