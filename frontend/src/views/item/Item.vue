<template>
  <div class="page fp-page" :class="{ 'fp-search-layout': !user.isGuest && finding }">
    <section v-if="user.isGuest" class="fp-guest card" aria-labelledby="fp-guest-title">
      <svg
        viewBox="0 0 160 116"
        width="154"
        aria-hidden="true"
        fill="none"
        stroke="currentColor"
        stroke-width="3"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <path opacity=".09" fill="currentColor" stroke="none" d="M22 18H118V51H136V92H22Z" />
        <path d="M86 92H22V18H118V51H136V64M22 59H51M67 59H84V18M84 59V74M84 92V86" />
        <path opacity=".55" stroke-width="1.5" d="M51 59V43Q67 43 67 59M84 74H72Q72 86 84 86M22 10H118M22 6v8M118 6v8" />
        <rect x="34" y="28" width="24" height="9" rx="3" />
        <rect x="93" y="27" width="14" height="19" rx="2" />
        <circle cx="112" cy="79" r="15" fill="var(--color-card)" />
        <path d="M123 90l15 15" stroke-width="7" />
        <path d="M107 80a6 6 0 0 1 5-7" opacity=".6" />
      </svg>
      <h2 id="fp-guest-title">{{ $t(finding ? 'windowTools.findGuestTitle' : 'windowTools.planGuestTitle') }}</h2>
      <p>{{ $t(finding ? 'windowTools.findGuestHelp' : 'windowTools.planGuestHelp') }}</p>
      <div>
        <router-link class="fp-guest-start" :to="{ path: '/login', query: { redirect: finding ? '/item?focus=search' : '/item' } }">{{
          $t('windowTools.guestSignIn')
        }}</router-link>
        <router-link to="/home">{{ $t('windowTools.guestHome') }}</router-link>
      </div>
    </section>
    <template v-else>
      <!-- 户型图主面板(常驻:工具栏 + 画布 + 编辑侧栏 + 弹窗) -->
      <TouchItems
        v-if="route.query.tap === 'OPEN' && (route.query.box || route.query.itemId)"
        :key="[user.userInfo?.id, user.userInfo?.familyId, route.fullPath].join('/')"
        @locate="showLocation"
      />
      <FloorPlanPanel
        :key="[user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role].join('/')"
        ref="panelRef"
        v-model:list-mode="listMode"
        :tab="tab"
        :keyword="keyword"
        :room-filter="roomFilter"
        :room-house-filter="roomHouseFilter"
      />

      <!-- 每次只挂载当前列表。关键词、筛选和选中项由本页保留。 -->
      <div v-if="listMode" ref="listPane" class="fp-list">
        <el-tabs v-model="tab">
          <el-tab-pane :label="$t('item.houses')" name="houses">
            <HousesTab
              v-if="tab === 'houses'"
              v-model:query="queries.houses"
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
              v-if="tab === 'rooms'"
              v-model:query="queries.rooms"
              v-model:room-house-filter="roomHouseFilter"
              :houses="houses"
              :rooms="roomHouseFilter ? rooms.filter((r) => sameId(r.houseId, roomHouseFilter)) : rooms"
              @add="openRoom()"
              @edit="openRoom"
              @remove="removeRoom"
            />
          </el-tab-pane>
          <el-tab-pane :label="$t('item.furnitures')" name="furnitures">
            <FurnituresTab
              v-if="tab === 'furnitures'"
              v-model:query="queries.furnitures"
              :houses="houses"
              v-model:room-filter="roomFilter"
              :rooms="rooms"
              :furnitures="roomFilter ? furnitures.filter((r) => sameId(r.roomId, roomFilter)) : furnitures"
              @add="openFurniture()"
              @edit="openFurniture"
              @remove="removeFurniture"
            />
          </el-tab-pane>
          <el-tab-pane :label="$t('item.items')" name="items">
            <ItemsTab
              v-if="tab === 'items'"
              v-model:keyword="keyword"
              v-model:filter="itemFilter"
              :items="items"
              :select-mode="selectMode"
              :selected-ids="selectedIds"
              @search="loadItems"
              @toggle-select="toggleSelect"
              @pick="togglePick"
              @add="openItem()"
              @ai-register="openAiRegister"
              @batch="openBatchFurniture"
              @locate="showLocation"
              @edit="openItem"
              @remove="removeItem"
            />
          </el-tab-pane>
        </el-tabs>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, watch, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { sameId } from './itemLocation'
import HousesTab from './tabs/HousesTab.vue'
import RoomsTab from './tabs/RoomsTab.vue'
import FurnituresTab from './tabs/FurnituresTab.vue'
import TouchItems from './TouchItems.vue'
import ItemsTab from './tabs/ItemsTab.vue'
import FloorPlanPanel from './panels/FloorPlanPanel.vue'

// 户型图面板常驻并持有共享数据/CRUD,列表模式经模板 ref + defineExpose 取其数据/方法
const route = useRoute()
const finding = computed(() => route.query.focus === 'search')
const user = useUserStore()
const panelRef = ref(null)
const listMode = ref(false)
const tab = ref('houses')
const queries = ref({ houses: '', rooms: '', furnitures: '' })
const keyword = ref('')
const roomFilter = ref(null)
const roomHouseFilter = ref(null)
const itemFilter = ref('allItems'),
  listPane = ref(null)
let savedList = null
watch(tab, () => {
  if (listPane.value) listPane.value.scrollTop = 0
})
function showLocation(row) {
  savedList = { offset: listPane.value?.scrollTop || 0, id: row.id }
  panelRef.value?.locateFromList(row)
}
watch(listMode, async (show) => {
  if (!show || !savedList) return
  const { offset, id } = savedList
  savedList = null
  await nextTick()
  if (!listPane.value) return
  const selected = listPane.value.querySelector('[data-item-id="' + id + '"]')
  selected?.focus({ preventScroll: true })
  listPane.value.scrollTop = offset
  if (selected) {
    const area = listPane.value.getBoundingClientRect(),
      rect = selected.getBoundingClientRect()
    if (rect.bottom <= area.top || rect.top >= area.bottom) selected.scrollIntoView({ block: 'nearest' })
  }
})
watch(
  () => [user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role].join('/'),
  () => {
    savedList = null
    tab.value = 'houses'
    keyword.value = ''
    listMode.value = false
    itemFilter.value = 'allItems'
    queries.value = { houses: '', rooms: '', furnitures: '' }
    roomFilter.value = roomHouseFilter.value = null
  },
)

const houses = computed(() => panelRef.value?.houses || [])
const rooms = computed(() => panelRef.value?.rooms || [])
const furnitures = computed(() => panelRef.value?.furnitures || [])
const items = computed(() => panelRef.value?.items || [])
const selectMode = computed(() => panelRef.value?.selectMode ?? false)
const selectedIds = computed(() => panelRef.value?.selectedIds || [])

const loadItems = () => panelRef.value?.loadItems()
const openHouse = (row) => panelRef.value?.openHouse(row)
const openRoom = (row) => panelRef.value?.openRoom(row)
const openFurniture = (row) => panelRef.value?.openFurniture(row)
const openItem = (row) => panelRef.value?.openItem(row)
const openAiRegister = () => panelRef.value?.openAiRegister()
const openBatchFurniture = (hidden) => panelRef.value?.openBatchFurniture(hidden)
const removeHouse = (row) => panelRef.value?.removeHouse(row)
const removeRoom = (row) => panelRef.value?.removeRoom(row)
const removeFurniture = (row) => panelRef.value?.removeFurniture(row)
const removeItem = (row) => panelRef.value?.removeItem(row)
const toggleSelect = () => panelRef.value?.toggleSelect()
const togglePick = (it) => panelRef.value?.togglePick(it)
const openHouseShare = (row) => panelRef.value?.openHouseShare(row)
</script>

<style scoped>
.fp-page {
  --fp-ime-inset: 0px;
  display: flex;
  flex-direction: column;
  height: 100vh;
  height: 100dvh;
}
@media (min-width: 1200px) {
  .fp-page:has(> .fp-edit-strip) {
    container: drafting / inline-size;
  }
}
.fp-guest {
  align-self: center;
  max-width: min(410px, 100%);
  margin-block: auto;
  flex: none;
  text-align: center;
  padding: clamp(16px, 5vw, 36px);
  overflow-wrap: anywhere;
}
.fp-guest svg {
  color: var(--color-brand);
  max-height: min(110px, 22dvh);
}
.fp-guest h2 {
  font-size: 1.28rem;
  margin: 14px 0 8px;
}
.fp-guest p {
  color: var(--color-text-secondary);
  line-height: 1.7;
  margin: 0 auto 22px;
  max-width: 22em;
}
.fp-guest > div {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}
.fp-guest a {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 8px 14px;
  border-radius: 12px;
  color: var(--color-text);
  text-decoration: none;
  font-weight: 600;
}
.fp-guest .fp-guest-start {
  background: var(--color-brand);
  color: var(--color-brand-text);
}
.fp-guest a:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 3px;
}
@media (max-height: 440px) {
  .fp-guest svg {
    display: none;
  }
  .fp-guest h2 {
    margin-top: 0;
  }
  .fp-guest p {
    margin-bottom: 10px;
  }
}
.fp-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.fp-list :deep(.el-tabs__content) {
  overflow: clip;
}
/* 页面工具栏在手机外壳里默认压缩到 34px。这里的按钮承担编辑、选择与批量操作。 */
@media (max-width: 899px), (pointer: coarse) {
  .fp-page .fp-list :deep(.el-tabs__item),
  .fp-page .fp-list :deep(.page-toolbar .el-button:not(.is-link)),
  .fp-page .fp-list :deep(.page-toolbar .el-select__wrapper),
  .fp-page .fp-list :deep(.page-toolbar .el-input__wrapper),
  .fp-page .fp-list :deep(.item-ops .el-button),
  .fp-page :deep(.fp-topbar .fp-top-actions .el-button:not(.is-link)) {
    min-height: 44px;
    min-width: 44px;
  }
}
@media (min-height: 450px) {
  .fp-list :deep(.picking-items) {
    position: sticky;
    top: 0;
    z-index: var(--z-content);
    background: var(--color-card);
    border-bottom: 1px solid var(--color-border);
  }
  .fp-list :deep(.item-card.is-pick) {
    scroll-margin-top: 110px;
  }
}
@media (min-width: 900px) {
  .fp-page.fp-search-layout {
    display: grid;
    grid-template-columns: minmax(min(345px, 40%), 1fr) minmax(0, 2fr);
    grid-template-rows: auto minmax(0, 1fr);
    gap: 12px;
    height: calc(100dvh - 100px);
  }
}
@media (min-width: 900px) {
  html.theme-warm :where(.gc-main) .fp-page.fp-search-layout:not(:has(> .write-notice, > .fp-topbar)) {
    grid-template-rows: minmax(0, 1fr);
    gap: 0;
  }
}
:global(html.fp-edit-focus .mobile-tabbar) {
  display: none;
}
/* 编辑时需要分辨辅助线、图钉与尺寸，保留用户的光影设置，退出后自动恢复。 */
:global(html.fp-edit-focus .sun-light-layer:not(.is-preview)) {
  visibility: hidden;
}
:global(html.fp-edit-focus:has(.plan-inspect.compact) .mobile-layout .mobile-header) {
  display: none;
}
:global(html.fp-edit-focus .mobile-layout .mobile-sub-content:has(.plan-inspect.compact)) {
  padding-top: var(--safe-area-inset-top, 0px);
}
.fp-page:has(.plan-inspect.compact) :deep(:is(.fp-topbar, .toolbar-holder, .fp-edit-strip)) {
  display: none;
}
.fp-page:has(.plan-inspect.compact) :deep(.fp-main) {
  flex-direction: column;
}
:global(html.fp-edit-focus .mobile-layout.has-tabbar .mobile-sub-content:has(> .fp-page)) {
  padding-bottom: var(--safe-area-inset-bottom, 0px);
}
@media (max-height: 469px) and (orientation: landscape) {
  :global(html.fp-edit-focus .mobile-layout .mobile-header) {
    display: none;
  }
  :global(html.fp-edit-focus .mobile-layout .mobile-sub-content:has(> .fp-page)) {
    padding-top: var(--safe-area-inset-top, 0px);
  }
}
@media (max-width: 899px) and (max-height: 550px) {
  .mobile-sub-content .fp-page {
    padding-block: 3px;
  }
  .mobile-sub-content .fp-page :deep(.fp-topbar) {
    padding-bottom: 3px;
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
  height: calc(100% - var(--fp-ime-inset));
}
.mobile-sub-content .fp-page :deep(.fp-topbar) {
  gap: 6px;
  padding: 0 0 8px;
}
:global(.item-change-review .el-message-box__message p) {
  white-space: pre-line;
  line-height: 1.75;
  overflow-wrap: anywhere;
  max-height: 55dvh;
  overflow-y: auto;
}
</style>
