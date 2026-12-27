<template>
  <div class="page fp-page" :class="{ 'fp-search-layout': $route.query.focus === 'search' }">
    <!-- 户型图主面板(常驻:工具栏 + 画布 + 编辑侧栏 + 弹窗) -->
    <FloorPlanPanel
      :key="[user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role].join('/')"
      ref="panelRef"
      v-model:list-mode="listMode"
      :tab="tab"
      :keyword="keyword"
      :room-filter="roomFilter"
      :room-house-filter="roomHouseFilter"
    />

    <!-- 列表模式(旧 CRUD) -->
    <div v-if="listMode" class="fp-list">
      <el-tabs v-model="tab">
        <el-tab-pane :label="$t('item.houses')" name="houses">
          <HousesTab
            :houses="houses"
            :can-share="user.isOwner"
            @add="openHouse()"
            @edit="openHouse"
            @remove="removeHouse"
            @share="openHouseShare"
          />
        </el-tab-pane>
        <el-tab-pane :label="$t('item.rooms')" name="rooms">
          <RoomsTab
            v-model:room-house-filter="roomHouseFilter"
            :houses="houses"
            :rooms="rooms"
            @filter-change="loadRooms"
            @add="openRoom()"
            @edit="openRoom"
            @remove="removeRoom"
          />
        </el-tab-pane>
        <el-tab-pane :label="$t('item.furnitures')" name="furnitures">
          <FurnituresTab
            v-model:room-filter="roomFilter"
            :rooms="rooms"
            :furnitures="furnitures"
            @filter-change="loadFurnitures"
            @add="openFurniture()"
            @edit="openFurniture"
            @remove="removeFurniture"
          />
        </el-tab-pane>
        <el-tab-pane :label="$t('item.items')" name="items">
          <ItemsTab
            v-model:keyword="keyword"
            :items="items"
            :select-mode="selectMode"
            :selected-ids="selectedIds"
            @search="loadItems"
            @toggle-select="toggleSelect"
            @pick="togglePick"
            @add="openItem()"
            @ai-register="openAiRegister"
            @batch="openBatchFurniture"
            @edit="openItem"
            @remove="removeItem"
          />
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 房子协作共享(仅房主家长可调整) -->
    <HouseShareDialog ref="shareDialogRef" @saved="onShareSaved" />
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useUserStore } from '@/stores/user'
import HousesTab from './tabs/HousesTab.vue'
import RoomsTab from './tabs/RoomsTab.vue'
import FurnituresTab from './tabs/FurnituresTab.vue'
import ItemsTab from './tabs/ItemsTab.vue'
import FloorPlanPanel from './panels/FloorPlanPanel.vue'
import HouseShareDialog from './dialogs/HouseShareDialog.vue'

// 户型图面板常驻并持有共享数据/CRUD,列表模式经模板 ref + defineExpose 取其数据/方法
const user = useUserStore()
const panelRef = ref(null)
const shareDialogRef = ref(null)
const listMode = ref(false)
const tab = ref('houses')
const keyword = ref('')
const roomFilter = ref(null)
const roomHouseFilter = ref(null)

const houses = computed(() => panelRef.value?.houses || [])
const rooms = computed(() => panelRef.value?.rooms || [])
const furnitures = computed(() => panelRef.value?.furnitures || [])
const items = computed(() => panelRef.value?.items || [])
const selectMode = computed(() => panelRef.value?.selectMode ?? false)
const selectedIds = computed(() => panelRef.value?.selectedIds || [])

const loadRooms = () => panelRef.value?.loadRooms()
const loadFurnitures = () => panelRef.value?.loadFurnitures()
const loadItems = () => panelRef.value?.loadItems()
const openHouse = (row) => panelRef.value?.openHouse(row)
const openRoom = (row) => panelRef.value?.openRoom(row)
const openFurniture = (row) => panelRef.value?.openFurniture(row)
const openItem = (row) => panelRef.value?.openItem(row)
const openAiRegister = () => panelRef.value?.openAiRegister()
const openBatchFurniture = () => panelRef.value?.openBatchFurniture()
const removeHouse = (row) => panelRef.value?.removeHouse(row)
const removeRoom = (row) => panelRef.value?.removeRoom(row)
const removeFurniture = (row) => panelRef.value?.removeFurniture(row)
const removeItem = (row) => panelRef.value?.removeItem(row)
const toggleSelect = () => panelRef.value?.toggleSelect()
const togglePick = (it) => panelRef.value?.togglePick(it)
const openHouseShare = (row) => shareDialogRef.value?.open(row)
const onShareSaved = () => panelRef.value?.loadHouses()
</script>

<style scoped>
.fp-page {
  display: flex;
  flex-direction: column;
  max-width: none;
  width: 100%;
  height: 100vh;
  height: 100dvh;
}
.fp-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}
@media (min-width: 900px) {
  .fp-page.fp-search-layout {
    display: grid;
    grid-template-columns: minmax(230px, 1fr) minmax(0, 2fr);
    grid-template-rows: auto minmax(0, 1fr);
    gap: 12px;
    height: calc(100dvh - 100px);
  }
}
/* 暖居桌面外壳为户型图全出血把 gc-main/.page 的留白清零(见 main.css item 段),
 * 列表模式只是普通内容页,补回与其它内容页一致的 24px 留白,表格不再顶到容器边界。
 * 只在 gc-main 内生效(:where 不增优先级):手机布局没有这层清零,列表沿用 .page 的 12px 标尺,不再另补 */
html.theme-warm :where(.gc-main) .fp-list {
  padding: 24px;
}
@media (max-width: 768px) {
  .fp-page {
    height: calc(100dvh - 120px);
  }
}
/* 横屏手机也使用 MobileLayout。外壳本身已为顶栏、底栏和安全区留白，
   画板只占内容区，避免宽度越过 768px 后重新撑满整块屏幕。 */
:global(.mobile-sub-content:has(> .fp-page)) {
  min-height: 0;
  height: 100dvh;
}
.mobile-sub-content > .fp-page {
  height: 100%;
}
.mobile-sub-content .fp-page :deep(.fp-topbar) {
  gap: 6px;
  padding: 0 0 8px;
}
</style>
