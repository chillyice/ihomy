<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('kitchen.title'), to: '/kitchen' }, { label: $t('kitchen.ingredients') }]" />

    <PageToolbar>
      <div class="tb-left stock-search">
        <el-input
          v-model="keyword"
          :placeholder="$t('kitchen.ingredientName')"
          clearable
          prefix-icon="Search"
          @input="onSearch"
          style="max-width: 300px"
        />
      </div>
      <div class="tb-right stock-new">
        <el-button v-if="userStore.isLoggedIn" type="primary" round @click="openAdd">
          <el-icon><Plus /></el-icon> {{ $t('kitchen.guide.addStock') }}
        </el-button>
      </div>
    </PageToolbar>

    <!-- 横条列表 -->
    <div v-loading="loading" class="ingredient-list">
      <article v-for="item in items" :key="item.id" class="ingredient-bar glass paper-surface">
        <button type="button" class="bar-main" :title="$t('kitchen.takeOut')" @click="openTake(item)">
          <!-- 左半:图片 + 透明渐变 -->
          <span class="bar-image-wrap">
            <img v-if="item.image_url" :src="item.image_url" :alt="item.name" class="bar-image" loading="lazy" />
            <span v-else class="bar-image bar-image-empty">
              <el-icon><Bowl /></el-icon>
            </span>
            <span class="bar-image-overlay" />
          </span>
          <!-- 右半:名称 + 数量 -->
          <span class="bar-info">
            <span class="bar-name-row">
              <span class="bar-name">{{ item.name }}</span>
              <span v-if="warnInfo(item)" class="warn-badge" :class="warnInfo(item).level">{{ warnInfo(item).text }}</span>
            </span>
            <span class="bar-quantity">
              <span v-if="item.quantity != null" class="qty-num">{{ item.quantity }}</span>
              <span v-if="item.unit" class="qty-unit">{{ item.unit }}</span>
              <span v-if="item.quantity == null && !item.unit" class="qty-empty">—</span>
            </span>
            <span v-if="item.house_name" class="bar-location">
              <el-icon><Location /></el-icon>
              {{ item.house_name }} {{ item.room_name }} {{ item.furniture_name }}
            </span>
          </span>
        </button>
        <div class="bar-actions">
          <el-button
            circle
            :aria-label="$t('kitchen.takeOutOne') + ' · ' + item.name"
            :title="$t('kitchen.takeOutOne')"
            :disabled="!item.quantity || Number(item.quantity) < 1"
            :icon="Minus"
            @click="takeOne(item)"
          />
          <el-dropdown trigger="click" placement="bottom-end">
            <el-button circle text :aria-label="$t('kitchen.guide.stockActions') + ' · ' + item.name" :icon="MoreFilled" />
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item :icon="Edit" @click="openEdit(item)">{{ $t('kitchen.editIngredient') }}</el-dropdown-item>
                <el-dropdown-item divided :icon="Delete" @click="onDelete(item)"
                  ><span class="stock-delete">{{ $t('kitchen.delete') }}</span></el-dropdown-item
                >
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </article>

      <el-empty v-if="!loading && !items.length" :description="$t('kitchen.empty')" />
    </div>

    <!-- 编辑弹窗 -->
    <el-dialog v-model="dlg" append-to-body :title="form.id ? $t('kitchen.editIngredient') : $t('kitchen.guide.addStock')" width="500px">
      <el-form label-position="top">
        <!-- 图片上传 -->
        <el-form-item :label="$t('kitchen.ingredientImage')">
          <el-upload :show-file-list="false" :http-request="onUpload" accept="image/*">
            <img v-if="form.image_url" :src="form.image_url" class="image-preview" :alt="form.name || ''" />
            <el-button v-else
              ><el-icon><Plus /></el-icon> {{ $t('kitchen.ingredientImage') }}</el-button
            >
          </el-upload>
        </el-form-item>

        <!-- 名称 -->
        <el-form-item :label="$t('kitchen.ingredientName')" required>
          <el-input v-model="form.name" :placeholder="$t('kitchen.ingredientName')" />
        </el-form-item>

        <!-- 数量 + 单位 -->
        <div class="form-row-2">
          <el-form-item :label="$t('kitchen.ingredientQty')">
            <el-input-number v-model="form.quantity" :min="0" :precision="2" :step="1" :controls="false" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$t('kitchen.ingredientUnit')">
            <el-select
              v-model="form.unit"
              allow-create
              filterable
              clearable
              :placeholder="$t('kitchen.ingredientUnit')"
              style="width: 100%"
            >
              <el-option v-for="u in units" :key="u" :label="u" :value="u" />
            </el-select>
          </el-form-item>
        </div>

        <!-- 存入时间 + 保质期 -->
        <el-form-item :label="$t('kitchen.storedAt')">
          <el-date-picker
            v-model="form.storedAt"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            :placeholder="$t('kitchen.storedAtPh')"
            style="width: 100%"
          />
        </el-form-item>
        <div class="form-row-2">
          <el-form-item :label="$t('kitchen.shelfLife')">
            <el-input-number v-model="form.shelfLife" :min="0" :precision="0" :step="1" :controls="false" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$t('kitchen.shelfLifeUnit')">
            <el-select v-model="form.shelfLifeUnit" style="width: 100%">
              <el-option value="HOUR" :label="$t('kitchen.shelfLifeUnitHour')" />
              <el-option value="DAY" :label="$t('kitchen.shelfLifeUnitDay')" />
              <el-option value="MONTH" :label="$t('kitchen.shelfLifeUnitMonth')" />
            </el-select>
          </el-form-item>
        </div>

        <!-- 存放位置(三级级联) -->
        <el-form-item :label="$t('kitchen.ingredientLocation')">
          <el-cascader
            v-model="form.locationPath"
            :options="locationTree"
            :props="{ expandTrigger: 'hover', emitPath: true, checkStrictly: true }"
            :placeholder="$t('kitchen.ingredientLocationPh')"
            clearable
            style="width: 100%"
          />
        </el-form-item>

        <!-- 备注 -->
        <el-form-item :label="$t('kitchen.stepContent')">
          <el-input v-model="form.note" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlg = false">{{ $t('kitchen.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">{{ $t('kitchen.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 取出弹窗 -->
    <el-dialog v-model="takeDlg" append-to-body :title="$t('kitchen.takeOut')" width="420px">
      <div class="take-total">
        {{ $t('kitchen.currentQty') }}：
        <span class="take-total-num">{{ takeForm.total != null ? takeForm.total : '—' }}</span>
        <span v-if="takeForm.unit">{{ takeForm.unit }}</span>
      </div>
      <el-form label-position="top">
        <el-form-item :label="$t('kitchen.takeAmount')">
          <el-input-number v-model="takeForm.amount" :min="0" :precision="2" :step="1" style="width: 100%" />
        </el-form-item>
      </el-form>
      <div class="take-quick">
        <el-button
          v-for="q in quickAmounts"
          :key="q"
          size="small"
          round
          :type="isQuickActive(q) ? 'primary' : ''"
          @click="takeForm.amount = q"
          >{{ q }}</el-button
        >
      </div>
      <div v-if="sliderMax > 1" class="take-slider">
        <el-slider v-model="sliderVal" :min="1" :max="sliderMax" :marks="sliderMarks" @change="onSliderChange" />
      </div>
      <template #footer>
        <el-button @click="takeDlg = false">{{ $t('kitchen.cancel') }}</el-button>
        <el-button type="primary" :loading="takeSaving" @click="confirmTake">{{ $t('kitchen.takeOut') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Bowl, Edit, Delete, Location, Minus, MoreFilled } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { itemApi, fileApi } from '@/api'
import { useUserStore } from '@/stores/user'

const { t: $t } = useI18n()
const userStore = useUserStore()
const items = ref([])
const loading = ref(false)
const keyword = ref('')
const dlg = ref(false)
const saving = ref(false)

const units = ['个', '斤', '瓶', '袋', '克', '千克', '升', '毫升', '把', '根', '盒', '包']

const pad2 = (n) => String(n).padStart(2, '0')
const nowStr = () => {
  const d = new Date()
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}
const shelfTotalMs = (item) => {
  if (item.shelf_life == null || item.shelf_life === '' || Number(item.shelf_life) <= 0) return null
  const unit = item.shelf_life_unit || 'DAY'
  const factor = unit === 'HOUR' ? 3600e3 : unit === 'MONTH' ? 30 * 86400e3 : 86400e3
  return Number(item.shelf_life) * factor
}
const expiryOf = (item) => {
  if (!item.stored_at) return null
  const totalMs = shelfTotalMs(item)
  if (!totalMs) return null
  const base = new Date(String(item.stored_at).replace(' ', 'T')).getTime()
  if (Number.isNaN(base)) return null
  return new Date(base + totalMs)
}
// 三档预警:红=已过期;黄=总时长≤3天或剩余≤10%;绿=健康
const warnInfo = (item) => {
  const e = expiryOf(item)
  const totalMs = shelfTotalMs(item)
  if (!e || !totalMs) return null
  const date = `${e.getFullYear()}-${pad2(e.getMonth() + 1)}-${pad2(e.getDate())}`
  const remainingMs = e.getTime() - Date.now()
  if (remainingMs < 0) {
    const d = Math.ceil(-remainingMs / 86400e3)
    const text = d >= 1 ? $t('kitchen.overdueDays', { n: d }) : $t('kitchen.overdue')
    return { level: 'red', text: `${text} · ${$t('kitchen.expiresAt')} ${date}` }
  }
  const level = totalMs / 86400e3 <= 3 || remainingMs <= totalMs * 0.1 ? 'yellow' : 'green'
  const d = Math.ceil(remainingMs / 86400e3)
  const text = $t('kitchen.remainingDays', { n: d })
  return { level, text: `${text} · ${$t('kitchen.expiresAt')} ${date}` }
}
const form = reactive({
  id: null,
  name: '',
  image_url: '',
  quantity: null,
  unit: '',
  furnitureId: null,
  locationPath: [],
  note: '',
  storedAt: '',
  shelfLife: null,
  shelfLifeUnit: 'DAY',
})

// 取出(减少库存)
const takeDlg = ref(false)
const takeSaving = ref(false)
const takeForm = reactive({ id: null, total: null, unit: '', amount: 1 })

// 快捷取出数量:1/5/10 + 总数的 25%/33%/50%/66%/75%/100%(与 1/5/10 相同的去重)
const quickAmounts = computed(() => {
  const total = takeForm.total
  const set = new Set()
  ;[1, 5, 10].forEach((n) => set.add(n))
  if (total != null && total > 0) {
    ;[0.25, 0.33, 0.5, 0.66, 0.75, 1].forEach((p) => {
      const v = Math.round(total * p * 100) / 100
      if (v > 0) set.add(v)
    })
  }
  return [...set].sort((a, b) => a - b)
})

// 取出弹窗横向拖拉条:左 1 → 右 100%(总数),吸附点 = 1 + 25%/33%/50%/66%/75%/100%
const sliderMax = computed(() => {
  const t = Number(takeForm.total)
  return t == null || isNaN(t) || t < 1 ? 1 : t
})
const sliderStops = computed(() => {
  const total = Number(takeForm.total)
  const stops = []
  const seen = new Set()
  const add = (value, label) => {
    if (value != null && !isNaN(value) && value >= 1 && !seen.has(value)) {
      seen.add(value)
      stops.push({ value, label })
    }
  }
  add(1, '1')
  if (total != null && !isNaN(total) && total > 1) {
    ;[0.25, 0.33, 0.5, 0.66, 0.75, 1].forEach((p) => {
      add(Math.round(total * p * 100) / 100, Math.round(p * 100) + '%')
    })
  }
  return stops.sort((a, b) => a.value - b.value)
})
const sliderMarks = computed(() => {
  const m = {}
  sliderStops.value.forEach((s) => {
    m[s.value] = s.label
  })
  return m
})
const sliderVal = computed({
  get: () => {
    const a = Number(takeForm.amount)
    return a == null || isNaN(a) || a < 1 ? 1 : Math.min(a, sliderMax.value)
  },
  set: (v) => {
    takeForm.amount = v
  },
})
const onSliderChange = (val) => {
  const stops = sliderStops.value
  if (!stops.length) return
  let nearest = stops[0]
  let minDist = Infinity
  for (const s of stops) {
    const d = Math.abs(s.value - val)
    if (d < minDist) {
      minDist = d
      nearest = s
    }
  }
  takeForm.amount = nearest.value
}
const isQuickActive = (q) => Math.abs(Number(takeForm.amount) - q) < 0.005

// 存放位置树(house > room > furniture)
const houses = ref([])
const rooms = ref([])
const furnitures = ref([])

const locationTree = computed(() => {
  return houses.value.map((h) => ({
    value: h.id,
    label: h.name,
    children: rooms.value
      .filter((r) => r.houseId === h.id)
      .map((r) => ({
        value: r.id,
        label: r.name,
        children: furnitures.value
          .filter((f) => f.roomId === r.id)
          .map((f) => ({
            value: f.id,
            label: f.name,
          })),
      })),
  }))
})

const onSearch = () => {
  loadList()
}

const loadList = async () => {
  loading.value = true
  try {
    items.value = await itemApi.list({ type: 'INGREDIENT', keyword: keyword.value || undefined })
  } catch (e) {}
  loading.value = false
}

const loadLocations = async () => {
  try {
    try {
      await itemApi.defaultFridge()
    } catch (e) {} // 确保家庭默认冰箱存在(无则创建),失败不阻断位置树
    houses.value = await itemApi.houses()
    // 批量拉所有 room 和 furniture
    const roomPromises = houses.value.map((h) => itemApi.rooms(h.id))
    const roomResults = await Promise.all(roomPromises)
    rooms.value = roomResults.flat()
    const furnPromises = rooms.value.map((r) => itemApi.furnitures(r.id))
    const furnResults = await Promise.all(furnPromises)
    furnitures.value = furnResults.flat()
  } catch (e) {}
}

// 默认选中"冰箱"(家庭默认冰箱),没有则回退到"厨房"相关房间
const defaultLocation = () => {
  // 优先:冰箱(type 或名称含「冰箱」,已摆放进房间的)
  const fridge = furnitures.value.find((f) => f.type === '冰箱' || (f.name && f.name.includes('冰箱')))
  if (fridge && fridge.roomId) {
    const room = rooms.value.find((r) => r.id === fridge.roomId)
    const house = room ? houses.value.find((h) => h.id === room.houseId) : null
    if (house && room) return [house.id, room.id, fridge.id]
  }
  // 兜底:找名称含"厨房"的 room
  const kitchenRoom = rooms.value.find((r) => r.name && r.name.includes('厨房'))
  if (kitchenRoom) {
    const house = houses.value.find((h) => h.id === kitchenRoom.houseId)
    const furn = furnitures.value.find((f) => f.roomId === kitchenRoom.id)
    if (house && furn) {
      return [house.id, kitchenRoom.id, furn.id]
    }
    // 有厨房 room 但没有 furniture,返回到 room 级
    if (house) return [house.id, kitchenRoom.id]
  }
  return []
}

const openAdd = () => {
  Object.assign(form, {
    id: null,
    name: '',
    image_url: '',
    quantity: null,
    unit: '',
    furnitureId: null,
    locationPath: defaultLocation(),
    note: '',
    storedAt: nowStr(),
    shelfLife: null,
    shelfLifeUnit: 'DAY',
  })
  dlg.value = true
}

const openEdit = (item) => {
  Object.assign(form, {
    id: item.id,
    name: item.name,
    image_url: item.image_url || '',
    quantity: item.quantity != null ? Number(item.quantity) : null,
    unit: item.unit || '',
    furnitureId: item.furniture_id || null,
    locationPath: [],
    note: item.note || '',
    storedAt: item.stored_at || '',
    shelfLife: item.shelf_life != null ? Number(item.shelf_life) : null,
    shelfLifeUnit: item.shelf_life_unit || 'DAY',
  })
  // 反查级联路径
  if (item.furniture_id && item.room_id && item.house_id) {
    form.locationPath = [item.house_id, item.room_id, item.furniture_id]
  }
  dlg.value = true
}

const onUpload = async (options) => {
  try {
    const data = await fileApi.upload(options.file)
    form.image_url = data.url
  } catch (e) {}
}

const onSave = async () => {
  if (!form.name.trim()) {
    ElMessage.warning($t('kitchen.nameRequired'))
    return
  }
  saving.value = true
  try {
    // 级联取最后一级作为 furnitureId(仅 3 级路径时才有 furniture)
    const furnId = form.locationPath && form.locationPath.length === 3 ? form.locationPath[2] : null
    const body = {
      name: form.name,
      imageUrl: form.image_url,
      type: 'INGREDIENT',
      quantity: form.quantity,
      unit: form.unit,
      furnitureId: furnId,
      note: form.note,
      storedAt: form.storedAt || null,
      shelfLife: form.shelfLife,
      shelfLifeUnit: form.shelfLifeUnit,
    }
    if (form.id) {
      await itemApi.update(form.id, body)
    } else {
      await itemApi.create(body)
    }
    ElMessage.success($t('common.saved'))
    dlg.value = false
    loadList()
  } catch (e) {}
  saving.value = false
}

const onDelete = async (item) => {
  try {
    await ElMessageBox.confirm($t('kitchen.deleteConfirm'), { type: 'warning', closeOnClickModal: true })
    await itemApi.remove(item.id)
    ElMessage.success($t('common.deleted'))
    loadList()
  } catch (e) {}
}

const openTake = (item) => {
  Object.assign(takeForm, {
    id: item.id,
    total: item.quantity != null ? Number(item.quantity) : null,
    unit: item.unit || '',
    amount: 1,
  })
  takeDlg.value = true
}

const confirmTake = async () => {
  const amount = Number(takeForm.amount)
  if (!amount || amount <= 0) {
    ElMessage.warning($t('kitchen.takeAmountRequired'))
    return
  }
  if (takeForm.total != null && amount > takeForm.total) {
    ElMessage.warning($t('kitchen.takeExceeds'))
    return
  }
  takeSaving.value = true
  try {
    await itemApi.take(takeForm.id, amount)
    ElMessage.success($t('kitchen.taken'))
    takeDlg.value = false
    loadList()
  } catch (e) {}
  takeSaving.value = false
}

const takeOne = async (item) => {
  try {
    await itemApi.take(item.id, 1)
    ElMessage.success($t('kitchen.taken'))
    loadList()
  } catch (e) {}
}

onMounted(() => {
  loadLocations()
  loadList()
})
</script>

<style scoped>
.ingredient-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mobile-layout.has-tabbar .page-toolbar .stock-new.tb-right :deep(.el-button) {
  min-height: 44px;
}
.mobile-layout.has-tabbar .page-toolbar .stock-search.tb-left :deep(.el-input__wrapper) {
  min-height: 44px;
}
.stock-search.tb-left {
  flex: 1 1 7rem;
  min-width: 0;
}
.stock-new.tb-right :deep(.el-button),
.stock-search :deep(.el-input__wrapper) {
  min-height: 44px;
}
.stock-new.tb-right :deep(.el-button > span) {
  gap: 5px;
}
.ingredient-bar {
  display: flex;
  align-items: stretch;
  border-radius: 14px;
  overflow: hidden;
  border: 1px solid var(--color-border);
  background: var(--el-bg-color);
}
.bar-main {
  flex: 1;
  min-width: 0;
  display: flex;
  text-align: start;
  background: transparent;
  font: inherit;
  border: 0;
  padding: 0;
  cursor: pointer;
  color: inherit;
  align-items: stretch;
}
.bar-main:hover {
  background: var(--el-fill-color-light);
}
.bar-main:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -3px;
}
.bar-image-wrap {
  flex: 0 0 clamp(56px, 20%, 145px);
  min-height: 84px;
  position: relative;
  overflow: hidden;
}
.bar-image-wrap .bar-image {
  position: absolute;
  inset: 0;
}
.bar-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
  display: block;
}
.bar-image-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  font-size: 24px;
  color: var(--el-color-primary-light-5, #a0cfff);
  background: var(--el-fill-color-light, #f5f7fa);
}
.bar-image-overlay {
  position: absolute;
  inset: 0;
  background: linear-gradient(to right, transparent 0%, transparent 50%, var(--el-bg-color, rgba(255, 255, 255, 0.9)) 100%);
  pointer-events: none;
}

/* 右侧:名称 + 数量 + 位置 */
.bar-info {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
  padding: 8px 16px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
}
.bar-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
}
.bar-name-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.warn-badge {
  max-width: 100%;
  font-size: 12px;
  line-height: 1.35;
  padding: 3px 7px;
  border-radius: 8px;
  font-weight: 600;
}
.warn-badge.red {
  color: var(--el-color-danger, #f56c6c);
  background: rgba(245, 108, 108, 0.14);
}
.warn-badge.yellow {
  color: var(--color-warning);
  background: rgba(230, 162, 60, 0.16);
}
.warn-badge.green {
  color: var(--el-color-success, #67c23a);
  background: rgba(103, 194, 58, 0.14);
}
.bar-quantity {
  display: flex;
  align-items: baseline;
  gap: 4px;
}
.qty-num {
  font-size: 16px;
  font-weight: 700;
  color: var(--el-color-primary, #409eff);
}
.qty-unit {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.qty-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.bar-location {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-text-secondary);
}
.bar-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 6px 12px 6px 0;
  gap: 6px;
}
.bar-actions :deep(.el-button.is-circle) {
  width: 44px;
  height: 44px;
  padding: 0;
  margin: 0;
  font-size: 17px;
}
.stock-delete {
  color: var(--el-color-danger);
}
@media (max-width: 500px) {
  .bar-actions {
    flex-direction: column;
    gap: 4px;
    padding-right: 6px;
  }
}

/* 编辑弹窗 */
.form-row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.image-preview {
  width: 200px;
  height: 140px;
  object-fit: cover;
  border-radius: 8px;
}

/* 取出弹窗 */
.take-total {
  display: flex;
  align-items: baseline;
  gap: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
  margin-bottom: 12px;
}
.take-total-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--el-color-primary, #409eff);
}
.take-quick {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 4px;
}
.take-slider {
  margin-top: 14px;
  padding: 0 6px 10px;
}

html.dark:not(.warm-paper-page) .ingredient-bar {
  background: rgba(40, 44, 52, 0.6);
  border-color: rgba(255, 255, 255, 0.08);
}
html.dark:not(.warm-paper-page) .bar-image-overlay {
  background: linear-gradient(to right, transparent 0%, transparent 40%, rgba(40, 44, 52, 0.9) 100%);
}

@media (max-width: 600px) {
  .form-row-2 {
    grid-template-columns: 1fr;
  }
  .bar-info {
    padding: 10px 8px;
  }
  .bar-name {
    font-size: 16px;
  }
}

html.warm-paper-page .ingredient-bar {
  border-color: var(--color-border);
  backdrop-filter: none;
  -webkit-backdrop-filter: none;
}
</style>
