<template>
  <header v-if="theme.theme === 'window' && mode !== 'edit'" class="finder-heading">
    <h2>{{ $t(focusedSearch && !mapOpen ? 'windowTools.find' : 'windowTools.houseMap') }}</h2>
    <div v-if="focusedSearch && !mapOpen && houses.length" class="finder-houses">
      <button v-for="house in houses" :key="house.id" @click="browseHouse(house.id)">
        {{ houseLabel(house) }} <span aria-hidden="true">↗</span>
      </button>
    </div>
    <router-link v-else-if="!focusedSearch" to="/item?focus=search">{{ $t('windowTools.find') }}</router-link>
  </header>
  <!-- 顶栏 -->
  <PageToolbar root-class="fp-topbar" :holder-margin="0" always>
    <el-select
      v-if="!focusedSearch || mapOpen"
      v-model="currentHouseId"
      :placeholder="$t('item.pickHouse')"
      class="fp-house"
      :disabled="savingEdit || drawingRoom"
      @change="onHouseChange"
    >
      <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
    </el-select>
    <template v-if="mode === 'edit'">
      <el-select
        v-if="floors.length > 1"
        :model-value="currentFloor"
        class="fp-level-picker"
        :disabled="drawingRoom || savingEdit"
        :aria-label="$t('windowTools.chooseFloor')"
        @change="switchFloor"
      >
        <el-option v-for="level in floors" :key="level" :label="level + 'F'" :value="level" />
      </el-select>
      <span v-else class="current-level">{{ currentFloor }}F</span>
      <el-button
        class="edit-fit manage-levels"
        :disabled="savingEdit || drawingRoom || !planReady"
        :title="$t('windowTools.manageFloors')"
        :aria-label="$t('windowTools.manageFloors')"
        @click="manageLevels = true"
      >
        <svg viewBox="0 0 24 24" class="fp-fit-ico" aria-hidden="true"><path d="M2 7 12 2l10 5-10 5ZM2 12l10 5 10-5M2 17l10 5 10-5" /></svg>
        <span class="edit-wide">{{ $t('windowTools.manageFloors') }}</span>
      </el-button>
      <el-button :title="$t('item.fitView')" :aria-label="$t('item.fitView')" class="edit-fit" @click="canvasRef?.fit()">
        <svg viewBox="0 0 24 24" class="fp-fit-ico"><path d="M4 9V4h5m6 0h5v5m0 6v5h-5m-6 0H4v-5" /></svg>
      </el-button>
      <span v-if="savingEdit" class="save-state" role="status">{{ $t('windowTools.savingPlanShort') }}</span>
    </template>
    <el-input
      v-else
      ref="searchInput"
      v-model="searchKeyword"
      :placeholder="$t('item.searchPh')"
      clearable
      class="fp-search"
      @keyup.enter="onSearch"
      @clear="clearSearch"
    >
      <template #prefix
        ><el-icon><Search /></el-icon
      ></template>
    </el-input>
    <el-button v-if="focusedSearch && userStore.isLoggedIn" type="primary" :disabled="!searchKeyword.trim()" @click="onSearch">{{
      $t('windowTools.find')
    }}</el-button>
    <el-button
      v-if="mode !== 'edit'"
      class="fp-voice"
      :disabled="!userStore.isLoggedIn"
      :class="{ recording: voiceRecording }"
      :title="voiceRecording ? $t('item.voiceStop') : $t('item.voiceSearch')"
      :loading="voiceProcessing"
      @click="toggleVoiceSearch"
    >
      <el-icon><Microphone /></el-icon>
    </el-button>
    <div class="fp-top-actions">
      <el-button v-if="focusedSearch" @click="mapOpen ? navigateBack(router) : showMap()">{{
        $t(mapOpen ? 'windowTools.backResults' : 'windowTools.browseMap')
      }}</el-button>
      <el-button v-else-if="mode !== 'edit'" @click="listMode = !listMode">{{
        listMode ? $t('item.done') : $t('item.listView')
      }}</el-button>
      <el-button
        v-if="!focusedSearch && !listMode && houses.length && userStore.isLoggedIn"
        type="primary"
        class="fp-edit-btn"
        :aria-label="$t(mode === 'edit' ? 'item.done' : 'item.editFloorPlan')"
        :disabled="savingEdit || (!planReady && mode !== 'edit')"
        @click="toggleEdit"
      >
        <span class="edit-wide">{{ mode === 'edit' ? $t('item.done') : $t('item.editFloorPlan') }}</span
        ><span class="edit-small" aria-hidden="true">{{ mode === 'edit' ? '✓' : '✎' }}</span></el-button
      >
    </div>
  </PageToolbar>

  <section
    v-if="focusedSearch"
    class="card search-summary"
    :class="{ 'showing-map': mapOpen && (!searched || mapped.length) && !searchBusy && !searchFailure }"
    aria-live="polite"
  >
    <strong
      >{{ $t('item.searchResults') }}<template v-if="searchResults.length"> · {{ searchResults.length }}</template></strong
    >
    <p v-if="!userStore.isLoggedIn">{{ $t('item.guestEmpty') }}</p>
    <p v-else-if="searchBusy">{{ $t(aiSearching ? 'item.aiSearching' : 'common.loading') }}</p>
    <p v-else-if="searchFailure">
      {{ $t('windowTools.searchFailed') }} <el-button text @click="onSearch">{{ $t('common.retry') }}</el-button>
    </p>
    <p v-else-if="!searchResults.length">{{ $t(searched ? 'item.noResults' : 'windowTools.query') }}</p>
    <span v-if="searchResults.length" class="fp-src-tag" :class="{ ai: searchSource === 'ai' }">{{
      $t(searchSource === 'ai' ? 'item.aiFindTag' : 'item.keywordTag')
    }}</span>
    <el-select v-if="locations.length > 1" v-model="locationKey" class="result-filter" :aria-label="$t('windowTools.filterLocation')">
      <el-option value="all" :label="$t('windowTools.allLocations')" />
      <el-option v-for="group in locations" :key="group.key" :value="group.key" :label="group.label + ' · ' + group.count" />
    </el-select>
    <article v-for="it in visibleResults" :key="it.id" :class="{ selected: activeId === it.id }">
      <img v-if="it.image_url" :src="it.image_url" loading="lazy" alt="" />
      <div>
        <strong>{{ it.name }}</strong>
        <p>{{ locationText(it) }}</p>
        <b v-if="it.position">{{ it.position }}</b>
        <p v-if="activeId === it.id && missingMarker">{{ $t('windowTools.noMarker') }}</p>
      </div>
      <el-button v-if="canLocate(it)" text type="primary" :aria-label="$t('windowTools.onMap') + ' ' + it.name" @click="showMap(it)">{{
        $t('windowTools.onMap')
      }}</el-button>
    </article>
  </section>
  <div v-if="mapOpen && activeItem" class="card map-current" aria-live="polite">
    <el-button v-if="mapped.length > 1" circle :aria-label="$t('windowTools.prevItem')" @click="stepHit(-1)">‹</el-button>
    <div>
      <strong>{{ activeItem.name }} · {{ mapped.indexOf(activeItem) + 1 }} / {{ mapped.length }}</strong>
      <div>{{ fullPath(activeItem) }}</div>
      <small v-if="missingMarker">{{ $t('windowTools.noMarker') }}</small>
    </div>
    <el-button v-if="mapped.length > 1" circle :aria-label="$t('windowTools.nextItem')" @click="stepHit(1)">›</el-button>
  </div>
  <div v-if="mode === 'edit' && !listMode && planReady" class="fp-edit-strip card" :inert="savingEdit">
    <div class="edit-actions" :lang="locale" role="group" :aria-label="$t('item.editFloorPlan')">
      <button
        v-for="entry in drawTools"
        :key="entry.id"
        class="draw-action"
        :aria-label="$t('windowTools.' + entry.label)"
        :title="$t('windowTools.' + entry.label)"
        :aria-pressed="tool === entry.id"
        @click="selectTool(entry.id)"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="entry.icon" /></svg>
        <span>{{ $t('windowTools.' + entry.label) }}</span>
      </button>
      <button v-if="drawingRoom" :aria-pressed="snapDrawing" @click="snapDrawing = !snapDrawing">{{ $t('windowTools.snapTool') }}</button>
      <button
        v-else-if="tool === 'select'"
        class="size-entry"
        :aria-label="$t('windowTools.sizeRoom')"
        :title="$t('windowTools.sizeRoom')"
        @click="sizeOpen = true"
      >
        <span class="edit-wide">{{ $t('windowTools.sizeRoom') }}</span
        ><span class="size-small">{{ $t('windowTools.sizeShort') }}</span>
      </button>
      <span class="tool-divider"></span>
      <button
        v-for="redo in [false, true]"
        :key="String(redo)"
        :disabled="!canStep(redo)"
        :title="stepLabel(redo)"
        :aria-label="stepLabel(redo)"
        @click="stepEdit(redo)"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" :class="{ mirror: redo }"><path d="M9 4 3 10l6 6M4 10h10a7 7 0 0 1 7 7v2" /></svg>
      </button>
    </div>
    <div v-if="drawingRoom" class="draft-info">
      <span v-if="preset">{{ $t('windowTools.shapeHelp') }}</span>
      <span v-else-if="canvasRef?.draftError" role="alert">{{ $t('windowTools.invalidShape') }}</span>
      <span v-else-if="canvasRef?.measurements || canvasRef?.draftCount" class="draft-metrics">
        <span v-if="canvasRef.draftCount">{{ $t('windowTools.vertexCount', { n: canvasRef.draftCount }) }}</span>
        <b>{{ canvasRef.measurements }}</b>
      </span>
      <span v-else>{{ $t(tool === 'draw-poly' ? 'windowTools.polyHelp' : 'windowTools.rectHelp') }}</span>
      <button v-if="tool === 'draw-poly'" class="finish-shape" :disabled="!(canvasRef?.draftCount >= 3)" @click="canvasRef?.finishPoly()">
        {{ $t('windowTools.closeShape') }}
      </button>
      <button :title="$t('windowTools.cancelDrawing')" :aria-label="$t('windowTools.cancelDrawing')" @click="selectTool('select')">
        ×
      </button>
    </div>
  </div>
  <RoomSizeDialog v-model="sizeOpen" @choose="chooseTemplate" />
  <!-- 户型图主视图 -->
  <div
    v-if="!listMode"
    class="fp-main"
    :inert="savingEdit || floorTransition.phase === 'exit'"
    :class="{ 'search-map-preview': focusedSearch && !mapOpen }"
  >
    <!-- 空态(游客:只提示登录,不给「+ 新建」入口,免得点进一个存不下的表单) -->
    <div v-if="housesFailed || failedPlan === planKey" class="fp-empty fp-status" role="alert">
      <span>{{ $t('common.loadFailed') }}</span>
      <el-button type="primary" @click="housesFailed ? loadHouses() : loadFloorPlan()">{{ $t('common.retry') }}</el-button>
    </div>
    <div v-else-if="housesLoading || (houses.length && !planReady)" class="fp-empty fp-status" role="status">
      {{ $t('common.loading') }}
    </div>
    <div v-a11y-click v-else-if="!houses.length" class="fp-empty" @click="userStore.isLoggedIn && openHouse()">
      <div v-if="userStore.isLoggedIn" class="fp-empty-plus">+</div>
      <div class="fp-empty-text">{{ userStore.isGuest ? $t('item.guestEmpty') : $t('item.emptyFloorPlan') }}</div>
    </div>

    <template v-else>
      <!-- 编辑侧栏(酷家乐式) -->
      <div v-if="mode === 'edit'" class="fp-sidebar" :inert="drawingRoom">
        <div class="fp-side-tabs">
          <div v-a11y-click :class="['fp-side-tab', { on: sidebarTab === 'rooms' }]" @click="sidebarTab = 'rooms'">
            {{ $t('item.rooms') }}
          </div>
          <div v-a11y-click :class="['fp-side-tab', { on: sidebarTab === 'furnitures' }]" @click="sidebarTab = 'furnitures'">
            {{ $t('item.furnitures') }}
          </div>
        </div>
        <div class="fp-side-body">
          <!-- 房间 tab -->
          <template v-if="sidebarTab === 'rooms'">
            <div class="fp-tool-hint">{{ $t(toolHintKey) }}</div>
            <div class="fp-tools">
              <!-- 裁剪:剪刀(与画布 hover 剪刀同款) -->
              <el-tooltip :content="$t('item.cutTip')" placement="top" :show-after="300">
                <el-button :type="tool === 'cut' ? 'primary' : ''" class="fp-tool-ico" @click="tool = tool === 'cut' ? 'select' : 'cut'">
                  <svg viewBox="0 0 24 24" class="fp-ico">
                    <circle cx="7" cy="19" r="2.8" />
                    <circle cx="17" cy="19" r="2.8" />
                    <line x1="8.5" y1="16.5" x2="20" y2="4" />
                    <line x1="15.5" y1="16.5" x2="4" y2="4" /></svg
                  >{{ $t('item.cut') }}
                </el-button>
              </el-tooltip>
              <!-- 粘合:胶水瓶 -->
              <el-tooltip :content="$t('item.glueTip')" placement="top" :show-after="300">
                <el-button :type="tool === 'glue' ? 'primary' : ''" class="fp-tool-ico" @click="tool = tool === 'glue' ? 'select' : 'glue'">
                  <svg viewBox="0 0 24 24" class="fp-ico">
                    <rect x="9.7" y="2.5" width="4.6" height="3.6" rx="1" />
                    <path
                      d="M9.3 6.1 h5.4 v2.5 c1.8 1 2.8 2.7 2.8 4.7 v5.4 a2.3 2.3 0 0 1 -2.3 2.3 H8.8 a2.3 2.3 0 0 1 -2.3 -2.3 v-5.4 c0 -2 1 -3.7 2.8 -4.7 Z"
                    />
                    <line x1="8.5" y1="13.5" x2="15.5" y2="13.5" /></svg
                  >{{ $t('item.glue') }}
                </el-button>
              </el-tooltip>
              <!-- 上传底图:微型简约户型图(三个小矩形拼起来) -->
              <el-tooltip :content="$t('item.uploadFloorPlan')" placement="top" :show-after="300">
                <el-upload :show-file-list="false" :before-upload="uploadFloorPlan" accept="image/*,.pdf">
                  <el-button class="fp-tool-ico">
                    <svg viewBox="0 0 24 24" class="fp-ico">
                      <rect x="4" y="4.5" width="16" height="6.5" />
                      <rect x="4" y="11" width="7.6" height="8.5" />
                      <rect x="11.6" y="11" width="8.4" height="8.5" /></svg
                    >{{ $t('windowTools.baseImage') }}
                  </el-button>
                </el-upload>
              </el-tooltip>
              <!-- 标定:两点+虚线+端刻度(测距标注,对应点两点量距的交互) -->
              <el-tooltip :content="$t('item.calibrateTip')" placement="top" :show-after="300">
                <el-button
                  :type="tool === 'calibrate' ? 'primary' : ''"
                  class="fp-tool-ico"
                  @click="tool = tool === 'calibrate' ? 'select' : 'calibrate'"
                >
                  <svg viewBox="0 0 24 24" class="fp-ico">
                    <line x1="5" y1="17.5" x2="19" y2="6.5" stroke-dasharray="3 2.4" />
                    <line x1="3.8" y1="16" x2="6.2" y2="19" />
                    <line x1="17.8" y1="5" x2="20.2" y2="8" />
                    <circle cx="5" cy="17.5" r="1.9" fill="currentColor" stroke="none" />
                    <circle cx="19" cy="6.5" r="1.9" fill="currentColor" stroke="none" /></svg
                  >{{ $t('item.calibrate') }}
                </el-button>
              </el-tooltip>
              <!-- 尺子:测量两点距离;右下角小三角展示已保存尺子列表(点击跳转到对应户型图) -->
              <div class="fp-ruler-btn">
                <el-tooltip :content="$t('item.rulerTip')" placement="top" :show-after="300">
                  <el-button
                    :type="tool === 'ruler' ? 'primary' : ''"
                    class="fp-tool-ico"
                    @click="tool = tool === 'ruler' ? 'select' : 'ruler'"
                  >
                    <svg viewBox="0 0 24 24" class="fp-ico">
                      <rect x="4" y="9" width="16" height="6" rx="1" />
                      <line x1="7" y1="9" x2="7" y2="12.5" />
                      <line x1="10" y1="9" x2="10" y2="13.5" />
                      <line x1="13" y1="9" x2="13" y2="12.5" />
                      <line x1="16" y1="9" x2="16" y2="13.5" />
                      <line x1="19" y1="9" x2="19" y2="12.5" /></svg
                    >{{ $t('item.ruler') }}
                  </el-button>
                </el-tooltip>
                <el-popover
                  v-if="savedRulers.length"
                  v-model:visible="rulerPopVisible"
                  trigger="click"
                  placement="bottom-end"
                  :width="260"
                  popper-class="fp-ruler-pop"
                >
                  <template #reference>
                    <span class="fp-ruler-caret"
                      ><svg viewBox="0 0 8 6"><path d="M0 0l4 6 4-6z" /></svg
                    ></span>
                  </template>
                  <div class="fp-ruler-list">
                    <div class="fp-ruler-list-head">{{ $t('item.savedRulers') }}</div>
                    <div v-for="r in savedRulers" :key="r.id" class="fp-ruler-list-item">
                      <div v-a11y-click class="fp-ruler-list-info" @click="jumpToRuler(r)">
                        <span class="fp-ruler-list-name">{{ r.houseName }}</span>
                        <span class="fp-ruler-list-meta">{{ r.floor }}F · {{ r.meters }} m</span>
                      </div>
                      <el-button text size="small" type="danger" class="fp-ruler-list-del" @click.stop="deleteRuler(r)"
                        ><el-icon><Delete /></el-icon
                      ></el-button>
                    </div>
                  </div>
                </el-popover>
              </div>
              <!-- 调整底图:图片框+外扩箭头(底图分辨率与画布比例尺不一致时,拖动缩放对齐房间) -->
              <el-tooltip v-if="floorPlan.imageUrl" :content="$t('item.adjustBg')" placement="top" :show-after="300">
                <el-button
                  :type="tool === 'image' ? 'primary' : ''"
                  class="fp-tool-ico"
                  @click="tool = tool === 'image' ? 'select' : 'image'"
                >
                  <svg viewBox="0 0 24 24" class="fp-ico">
                    <rect x="4.5" y="8" width="10" height="9" rx="2" />
                    <path d="M14 8.5 L19.5 3 M19.5 3 h-4.2 M19.5 3 v4.2" /></svg
                  >{{ $t('item.adjustBg') }}
                </el-button>
              </el-tooltip>
            </div>
            <div v-if="floorPlan.imageUrl" class="fp-opacity-row">
              <span class="fp-opacity-label">{{ $t('item.floorPlanOpacity') }}</span>
              <el-slider v-model="floorPlanOpacity" :min="0.1" :max="1" :step="0.05" size="small" @change="saveOpacity" />
            </div>
            <!-- 已有房间列表 -->
            <template v-if="floorPlan.rooms.length">
              <div class="fp-side-head">
                <span>{{ $t('item.rooms') }}</span>
                <el-button v-if="!roomSelectMode" size="small" text @click="roomSelectMode = true">{{ $t('common.select') }}</el-button>
                <template v-else>
                  <el-button size="small" text type="danger" :disabled="!selectedRoomIds.length" @click="batchDeleteRooms"
                    >{{ $t('common.delete') }}({{ selectedRoomIds.length }})</el-button
                  >
                  <el-button size="small" text @click="() => ((roomSelectMode = false), (selectedRoomIds = []))">{{
                    $t('common.cancel')
                  }}</el-button>
                </template>
              </div>
              <div v-for="r in floorPlan.rooms" :key="r.id" class="fp-side-row">
                <!-- 常驻占位:多选模式切换时行高不变(非多选仅隐藏,保留空间) -->
                <el-checkbox v-model="selectedRoomIds" :value="r.id" class="fp-side-check" :class="{ 'is-off': !roomSelectMode }" />
                <span class="fp-side-name">{{ r.name }}</span>
                <span class="fp-side-icons">
                  <el-tooltip :content="$t('item.duplicate')" placement="top" :show-after="300">
                    <el-button size="small" text @click="onDuplicateRoom(r.id)"
                      ><el-icon><CopyDocument /></el-icon
                    ></el-button>
                  </el-tooltip>
                  <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
                    <el-button size="small" text type="danger" @click="removeRoom({ id: r.id })"
                      ><el-icon><Delete /></el-icon
                    ></el-button>
                  </el-tooltip>
                </span>
              </div>
            </template>
          </template>
          <!-- 家具 tab(家具库已合并进来) -->
          <template v-else-if="sidebarTab === 'furnitures'">
            <el-button type="primary" size="small" class="fp-tool-btn" @click="openFurniture()">{{ $t('item.addFurniture') }}</el-button>
            <div class="fp-side-head">{{ $t('item.furnPresets') }}</div>
            <div class="fp-presets">
              <div v-for="p in furnPresets" :key="p.type" class="fp-preset" draggable="true" @dragstart="onPresetDragStart($event, p)">
                <svg viewBox="0 0 24 24" class="fp-preset-ico">
                  <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(p.type)" :key="i" v-bind="pt.attrs" />
                </svg>
                <span class="fp-preset-name">{{ p.type }}</span>
              </div>
            </div>

            <div class="fp-side-head">{{ $t('item.placedFurniture') }}</div>
            <div v-for="f in floorFurnitures" :key="f.id" class="fp-side-furn">
              <div class="fp-side-row">
                <svg viewBox="0 0 24 24" class="fp-side-furn-ico">
                  <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(f.type)" :key="i" v-bind="pt.attrs" />
                </svg>
                <el-input
                  v-if="editingFurnId === f.id"
                  v-model="editingFurnName"
                  size="small"
                  class="fp-side-rename"
                  :ref="setFurnNameInput"
                  @keyup.enter="commitEditFurnName"
                  @blur="commitEditFurnName"
                />
                <span v-a11y-click v-else class="fp-side-name fp-side-name-editable" @click="startEditFurnName(f)">{{ f.name }}</span>
                <span class="fp-side-icons">
                  <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
                    <el-button size="small" text @click="openFurniture(f)"
                      ><el-icon><Edit /></el-icon
                    ></el-button>
                  </el-tooltip>
                  <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
                    <el-button size="small" text type="danger" @click="unplaceFurniture(f)"
                      ><el-icon><Delete /></el-icon
                    ></el-button>
                  </el-tooltip>
                </span>
              </div>
              <div class="fp-side-meta">
                <span v-if="furnRoomName(f)" class="fp-side-room">{{ furnRoomName(f) }}</span>
                <span v-if="f.note" class="fp-side-note">{{ f.note }}</span>
                <span class="fp-side-count">{{ furnItemCount(f) }} {{ $t('item.itemsCount') }}</span>
              </div>
            </div>
            <div v-if="!floorFurnitures.length" class="fp-tool-hint">{{ $t('item.emptyItems') }}</div>

            <div class="fp-side-head">{{ $t('item.library') }}</div>
            <div v-if="libraryFurnitures.length" class="desktop-hint fp-drag-hint">{{ $t('item.dragFurnHint') }}</div>
            <div
              v-for="f in libraryFurnitures"
              :key="f.id"
              class="fp-side-furn"
              draggable="true"
              @dragstart="onLibFurnDragStart($event, f)"
            >
              <div class="fp-side-row">
                <svg viewBox="0 0 24 24" class="fp-side-furn-ico">
                  <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(f.type)" :key="i" v-bind="pt.attrs" />
                </svg>
                <el-input
                  v-if="editingFurnId === f.id"
                  v-model="editingFurnName"
                  size="small"
                  class="fp-side-rename"
                  :ref="setFurnNameInput"
                  @keyup.enter="commitEditFurnName"
                  @blur="commitEditFurnName"
                />
                <span v-a11y-click v-else class="fp-side-name fp-side-name-editable" @click="startEditFurnName(f)">{{ f.name }}</span>
                <span class="fp-side-icons">
                  <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
                    <el-button size="small" text @click="openFurniture(f)"
                      ><el-icon><Edit /></el-icon
                    ></el-button>
                  </el-tooltip>
                  <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
                    <el-button size="small" text type="danger" @click="removeFurniture(f)"
                      ><el-icon><Delete /></el-icon
                    ></el-button>
                  </el-tooltip>
                </span>
              </div>
              <div class="fp-side-meta">
                <span v-if="f.note" class="fp-side-note">{{ f.note }}</span>
                <span class="fp-side-count">{{ furnItemCount(f) }} {{ $t('item.itemsCount') }}</span>
              </div>
            </div>
            <div v-if="!libraryFurnitures.length" class="fp-tool-hint">{{ $t('item.emptyItems') }}</div>
          </template>
        </div>
      </div>

      <!-- 画布 -->
      <FloorPlanCanvas
        ref="canvasRef"
        :mode="mode"
        :tool="tool"
        :show-thumb="mode !== 'edit'"
        :snap-drawing="snapDrawing"
        :preset="preset"
        :rooms="floorPlan.rooms"
        :furnitures="floorDesigned ? floorPlan.furnitures : []"
        :items="floorDesigned ? floorPlan.items : []"
        :image-url="floorPlan.imageUrl"
        :opacity="floorPlanOpacity"
        :highlight-item-ids="highlightItemIds"
        :selected-furniture-id="selectedFurnitureId"
        :scale="floorPlan.scale || 100"
        :image-transform="floorPlanImg"
        :fit-key="fitKey"
        :rulers="currentRulers"
        @save-room="onSaveRoomGeometry"
        @save-rooms="onSaveRoomsBatch"
        @save-furniture="onSaveFurnitureGeometry"
        @save-item="onSaveItemPlace"
        @create-room="onCreateRoom"
        @create-furniture="onCreateFurniture"
        @select-furniture="onSelectFurniture"
        @edit-furniture-items="onEditFurnitureItems"
        @calibrate="onCalibrate"
        @calibrate-confirm="onCalibrateConfirm"
        @edit-edge="onEditEdge"
        @delete-furniture="(id) => unplaceFurniture({ id })"
        @rename-room="onRenameRoom"
        @rename-furniture="onRenameFurniture"
        @cut-room="onCutRoom"
        @glue-rooms="onGlueRooms"
        @save-image-transform="onSaveImageTransform"
        @place-furniture="onPlaceFurnitureFromDrop"
        @save-rulers="onSaveRulers"
        :floor-transition="floorTransition"
      />

      <!-- 空楼层/未设计引导:无房间,或只录了房间数据还没画户型图(有底图或任一房间有形状才算已设计) -->
      <div
        v-a11y-click
        v-if="!floorDesigned && mode !== 'edit' && !focusedSearch && userStore.isLoggedIn"
        class="fp-guide"
        @click="toggleEdit"
      >
        <div class="fp-guide-title">{{ floorPlan.rooms.length ? $t('item.undesignedTitle') : $t('item.emptyFloorRoomsTitle') }}</div>
        <div class="fp-guide-text">{{ floorPlan.rooms.length ? $t('item.undesignedText') : $t('item.emptyFloorRoomsText') }}</div>
        <el-button type="primary" size="small">{{ $t('item.editFloorPlan') }}</el-button>
      </div>

      <div v-if="mode !== 'edit' && floors.length > 1" class="fp-floors">
        <button
          v-for="f in floors"
          :key="f"
          class="fp-floor"
          :class="{ on: f === currentFloor }"
          :aria-pressed="f === currentFloor"
          @click="switchFloor(f)"
        >
          {{ f }}F
        </button>
      </div>
      <!-- 适配视图:缩放平移后一键回到全景(撤销/保存不再自动重置视图) -->
      <button
        v-if="mode !== 'edit'"
        type="button"
        class="fp-fit"
        :aria-label="$t('item.fitView')"
        :title="$t('item.fitView')"
        @click="canvasRef?.fit()"
      >
        <svg viewBox="0 0 24 24" class="fp-fit-ico">
          <path
            d="M4 9 V6.5 A2.5 2.5 0 0 1 6.5 4 H9 M15 4 h2.5 A2.5 2.5 0 0 1 20 6.5 V9 M20 15 v2.5 a2.5 2.5 0 0 1 -2.5 2.5 H15 M9 20 H6.5 A2.5 2.5 0 0 1 4 17.5 V15"
          />
        </svg>
      </button>

      <!-- 搜索结果 -->
      <div v-if="!focusedSearch && searchResults.length" class="fp-results">
        <div class="fp-results-title">
          {{ $t('item.searchResults') }} ({{ searchResults.length }})
          <span class="fp-src-tag" :class="{ ai: searchSource === 'ai' }">
            {{ searchSource === 'ai' ? '✨ ' + $t('item.aiFindTag') : $t('item.keywordTag') }}
          </span>
        </div>
        <div
          v-a11y-click
          v-for="it in searchResults"
          :key="it.id"
          class="fp-result"
          :class="{ on: activeId === it.id }"
          @click="locateItem(it)"
        >
          <img v-if="it.image_url" :src="it.image_url" class="fp-result-ava" :alt="it.name || ''" />
          <div class="fp-result-text">
            <span class="fp-result-name">{{ it.name }}</span>
            <span class="fp-result-path">{{ fullPath(it) }}</span>
          </div>
        </div>
      </div>
      <div v-else-if="!focusedSearch && searchFailure" class="fp-results fp-search-hint">
        {{ $t('windowTools.searchFailed') }} <el-button text @click="onSearch">{{ $t('common.retry') }}</el-button>
      </div>
      <!-- 关键词无命中 → AI 语义找物兜底(俗称/别名/自然语言) -->
      <div v-else-if="!focusedSearch && aiSearching" class="fp-results fp-search-hint">✨ {{ $t('item.aiSearching') }}</div>
      <div v-else-if="!focusedSearch && searched" class="fp-results fp-search-hint">{{ $t('item.noResults') }}</div>
    </template>
  </div>

  <el-dialog
    v-model="manageLevels"
    append-to-body
    class="dialog-sm"
    :title="$t('windowTools.manageFloors')"
    :close-on-click-modal="false"
    :show-close="!levelBusy"
    :close-on-press-escape="!levelBusy"
    @closed="renamingFloor = null"
  >
    <div class="level-manager" :inert="levelBusy">
      <div v-for="(f, i) in floors" :key="f" class="level-line">
        <template v-if="renamingFloor === f">
          <input
            v-model="renameValue"
            class="fp-floor-input"
            :aria-label="$t('item.floorRename')"
            @keydown.enter.prevent="changeLevel(() => confirmRenameFloor(f))"
            @keydown.esc.stop="renamingFloor = null"
          />
          <el-button text @click="renamingFloor = null">{{ $t('common.cancel') }}</el-button>
          <el-button type="primary" @click="changeLevel(() => confirmRenameFloor(f))">{{ $t('common.confirm') }}</el-button>
        </template>
        <template v-else>
          <button class="fp-floor" :class="{ on: f === currentFloor }" :aria-pressed="f === currentFloor" @click="openLevel(f)">
            {{ f }}F
          </button>
          <button
            class="floor-action"
            :disabled="i === 0"
            :aria-label="$t('item.floorUp')"
            :title="$t('item.floorUp')"
            @click="changeLevel(() => swapFloor(f, floors[i - 1]))"
          >
            <el-icon><ArrowUp /></el-icon>
          </button>
          <button
            class="floor-action"
            :disabled="i === floors.length - 1"
            :aria-label="$t('item.floorDown')"
            :title="$t('item.floorDown')"
            @click="changeLevel(() => swapFloor(f, floors[i + 1]))"
          >
            <el-icon><ArrowDown /></el-icon>
          </button>
          <button class="floor-action" :aria-label="$t('item.floorRename')" :title="$t('item.floorRename')" @click="startRenameFloor(f)">
            <el-icon><Edit /></el-icon>
          </button>
          <button
            class="floor-action danger"
            :disabled="floors.length === 1"
            :aria-label="$t('item.floorDelete')"
            :title="$t('item.floorDelete')"
            @click="changeLevel(() => deleteFloor(f))"
          >
            <el-icon><Delete /></el-icon>
          </button>
        </template>
      </div>
    </div>
    <template #footer>
      <el-button class="level-new" :loading="levelBusy" @click="changeLevel(addFloor)">+ {{ $t('windowTools.newFloor') }}</el-button>
      <el-button type="primary" :disabled="levelBusy" @click="manageLevels = false">{{ $t('item.done') }}</el-button>
    </template>
  </el-dialog>
  <AiRegisterDialog
    v-model="aiDlg"
    v-model:text="aiText"
    :reply="aiReply"
    :putting="aiPutting"
    :recording="voiceRecording"
    :processing="voiceProcessing"
    @voice="toggleVoicePut"
    @confirm="confirmAiPut"
  />
  <ItemFormDialog ref="itemDialogRef" :houses="houses" :rooms="rooms" :furnitures="furnitures" :item-types="itemTypes" @saved="loadItems" />
  <BatchFurnDialog ref="batchFurnDialogRef" :selected-ids="selectedIds" :furnitures="furnitures" :rooms="rooms" @applied="onBatchApplied" />
  <RoomReshapeDialog
    v-if="reshapeDraft"
    :draft="reshapeDraft"
    :busy="reshaping"
    :scale="floorPlan.scale || 100"
    @cancel="reshapeDraft = null"
    @confirm="saveReshape"
  />
  <RoomDialog
    ref="roomDialogRef"
    :rooms="[...rooms, ...floorPlan.rooms]"
    :houses="houses"
    :scale="floorPlan.scale || 100"
    :unplaced="unplacedRooms"
    @saved="onRoomSaved"
    @resume="resumeDrawing"
  />
  <FurDialog ref="furDialogRef" :rooms="rooms" :furniture-types="furnitureTypes" @saved="onFurSaved" />
  <FurnItemsDialog ref="furnItemsDialogRef" :floor-plan="floorPlan" :item-types="itemTypes" @saved="loadFloorPlan" />
  <HouseDialog ref="houseDialogRef" @saved="loadHouses" />
</template>

<script setup>
import { validOutline, isRectangle, resizeEdge, moveMatchingCorners } from '../roomDraft'
import RoomSizeDialog from '../dialogs/RoomSizeDialog.vue'
import { planPayload, usePlanHistory } from '../usePlanHistory'
import { placePath, groupLocations, hasFloor } from '../itemLocation'
import { ref, computed, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useItemSearchStore } from '@/stores/itemSearch'
import { useThemeStore } from '@/stores/theme'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowUp, ArrowDown, Search, CopyDocument, Delete, Edit, Microphone } from '@element-plus/icons-vue'
import { itemApi, fileApi, aiApi } from '@/api'
import { useI18n } from 'vue-i18n'
import { furnitureIcon } from '@/utils/furnitureIcon'
import { splitPoly, mergePolys, pickDefaultFloor } from '@/utils/floorPlanGeom'
import { useVoiceRecorder } from '@/composables/useVoiceRecorder'
import { useUserStore } from '@/stores/user'
import FloorPlanCanvas from '../FloorPlanCanvas.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import AiRegisterDialog from '../dialogs/AiRegisterDialog.vue'
import ItemFormDialog from '../dialogs/ItemFormDialog.vue'
import BatchFurnDialog from '../dialogs/BatchFurnDialog.vue'
import RoomReshapeDialog from '../dialogs/RoomReshapeDialog.vue'
import RoomDialog from '../dialogs/RoomDialog.vue'
import FurDialog from '../dialogs/FurDialog.vue'
import FurnItemsDialog from '../dialogs/FurnItemsDialog.vue'
import HouseDialog from '../dialogs/HouseDialog.vue'

const props = defineProps({
  tab: { type: String, default: 'houses' },
  keyword: { type: String, default: '' },
  roomFilter: { type: [Number, String], default: null },
  roomHouseFilter: { type: [Number, String], default: null },
})
const listMode = defineModel('listMode', { default: false })

const { t, locale } = useI18n()
const userStore = useUserStore()
const itemTypes = ['KITCHENWARE', 'INGREDIENT', 'DAILY', 'CLOTHES', 'TOOL', 'OTHER']
const furnitureTypes = ['衣柜', '床', '冰箱', '书桌', '沙发', '茶几', '柜子', '餐桌', '书架', '其他']
// 预设家具(画布 px,默认 100px/m):拖入画布自动关联房间、按类型序号命名
const furnPresets = [
  { type: '衣柜', w: 120, h: 60 },
  { type: '床', w: 150, h: 200 },
  { type: '书桌', w: 120, h: 60 },
  { type: '餐桌', w: 140, h: 80 },
  { type: '沙发', w: 180, h: 90 },
  { type: '茶几', w: 90, h: 50 },
  { type: '冰箱', w: 70, h: 70 },
  { type: '柜子', w: 80, h: 40 },
]

// ---- 户型图状态 ----
const mode = ref('view') // view | edit
// 编辑态广播到 <html>(fp-edit-focus):外壳按它进「画板专注模式」——隐藏导航栏、主区拉宽、去底衬渐变
watch(mode, (m) => document.documentElement.classList.toggle('fp-edit-focus', m === 'edit'))
onBeforeUnmount(() => document.documentElement.classList.remove('fp-edit-focus'))
const tool = ref('select') // select | draw-rect | draw-poly
const sidebarTab = ref('rooms')
const rulerPopVisible = ref(false) // 尺子角标列表弹层显隐
const currentHouseId = ref(null)
const currentFloor = ref(1)
const floorPlan = ref({ rooms: [], furnitures: [], items: [], imageUrl: null, scale: 100 })
const route = useRoute()
const router = useRouter()
const searchMemory = useItemSearchStore()
const theme = useThemeStore()
async function browseHouse(id) {
  currentHouseId.value = id
  await onHouseChange()
  await showMap()
}
const focusedSearch = computed(() => route.query.focus === 'search')
const mapOpen = computed(() => focusedSearch.value && route.query.view === 'map')
const searchInput = ref(null)
const plainQuery = ref('')
const searchKeyword = computed({
  get: () => (focusedSearch.value ? searchMemory.query : plainQuery.value),
  set: (value) => {
    if (focusedSearch.value) searchMemory.query = value
    else plainQuery.value = value
  },
})
const searchBusy = ref(false)
const searchFailure = ref(false)
let searchSeq = 0
let alive = true
let defaultFloorDone = false // 房间数据到位后的默认层兜底只执行一次
const floorTouched = ref(false) // 用户/搜索已手动切层,不再自动覆盖默认层
const searchResults = ref([])
const selectedFurnitureId = ref(null)
const canvasRef = ref(null)
const fitKey = ref(0)
// 首次打开和换层先等真实几何数据，再挂载画布。保存同层几何时保留缩放、选中与撤销状态。
const housesLoading = ref(userStore.isLoggedIn)
const housesFailed = ref(false)
const planKey = computed(() => `${currentHouseId.value}:${currentFloor.value}`)
const loadedPlan = ref(null)
const failedPlan = ref(null)
const planReady = computed(() => !!currentHouseId.value && loadedPlan.value === planKey.value)
let switchSeq = 0
const floorTransition = ref({ direction: 'down', phase: '' })
// 侧栏提示随当前工具切换:裁剪/粘合/标定/底图显示各自操作说明,其余回退画图提示
const toolHintKey = computed(
  () =>
    ({ cut: 'item.cutTip', glue: 'item.glueTip', calibrate: 'item.calibrateTip', ruler: 'item.rulerTip', image: 'item.adjustBgTip' })[
      tool.value
    ] || 'windowTools.wallHelp',
)

// ---- 列表模式数据(旧 CRUD 的共享数据源) ----
const items = ref([])
const houses = ref([])
const rooms = ref([])
const furnitures = ref([])
// 物品多选 + 批量设置所属家具
const selectMode = ref(false)
const selectedIds = ref([])
// 房间批量编辑
const roomSelectMode = ref(false)
const selectedRoomIds = ref([])

const itemDialogRef = ref(null)
const batchFurnDialogRef = ref(null)
const roomDialogRef = ref(null)
const furDialogRef = ref(null)
const furnItemsDialogRef = ref(null)
const houseDialogRef = ref(null)

const editingFurnId = ref(null) // 侧栏家具名内联编辑中的家具 id
const editingFurnName = ref('')
let furnNameInput = null
const setFurnNameInput = (el) => {
  furnNameInput = el
}

const locationKey = ref('all')
const activeId = ref(null)
const missingMarker = ref(false)
const locationText = (it) => placePath(it) || t('windowTools.noLocation')
const fullPath = (it) => [placePath(it), it.position].filter(Boolean).join(' › ') || t('windowTools.noLocation')
const locations = computed(() => groupLocations(searchResults.value, t('windowTools.noLocation')))
const visibleResults = computed(() => locations.value.find((g) => g.key === locationKey.value)?.items ?? searchResults.value)
const canLocate = (it) => hasFloor(it) && houses.value.some((h) => Number(h.id) === Number(it.house_id))
const mapped = computed(() => visibleResults.value.filter(canLocate))
const activeItem = computed(() => mapped.value.find((it) => it.id === activeId.value))
const stepHit = (delta) =>
  showMap(mapped.value[(mapped.value.indexOf(activeItem.value) + delta + mapped.value.length) % mapped.value.length])
const highlightItemIds = computed(() => (activeItem.value ? [activeId.value] : visibleResults.value.map((it) => it.id)))
watch(
  planKey,
  () => {
    activeId.value = null
  },
  { flush: 'sync' },
)
watch(locationKey, () => {
  activeId.value = null
  searchMemory.selection = null
})

const floorFurnitures = computed(() => floorPlan.value.furnitures)
const libraryFurnitures = computed(() => furnitures.value.filter((f) => !f.roomId))
// 家具当前所在房间名 / 存放物品数(侧栏家具列表展示)
const furnRoomName = (f) => floorPlan.value.rooms.find((r) => Number(r.id) === Number(f.roomId))?.name || ''
const furnItemCount = (f) => floorPlan.value.items.filter((it) => Number(it.furnitureId) === Number(f.id)).length
const unplacedRooms = computed(() => floorPlan.value.rooms.filter((r) => !r.geometry || r.geometry.trim() === '[]'))
const currentHouse = computed(() => houses.value.find((h) => h.id === currentHouseId.value))
// 解析某房子的 floorPlans JSON(缺失或脏数据一律返回空对象)
const floorPlansOf = (house) => {
  if (house && house.floorPlans) {
    try {
      return JSON.parse(house.floorPlans)
    } catch {
      return {}
    }
  }
  return {}
}

const floors = computed(() => {
  const set = new Set()
  // 没上传底图的楼层也要能从其他楼层切入。
  for (const room of rooms.value) {
    if (room.houseId === currentHouseId.value && room.floor != null) set.add(room.floor)
  }
  floorPlan.value.rooms.forEach((r) => set.add(r.floor))
  const house = currentHouse.value
  if (house && house.floorPlans) {
    try {
      const fp = floorPlansOf(house)
      Object.keys(fp).forEach((k) => {
        if (k !== 'floorOrder') set.add(Number(k))
      })
      // 按 floorOrder 排序(若配置了)
      const order = fp.floorOrder || []
      if (order.length) {
        set.add(currentFloor.value)
        return [...set].sort((a, b) => {
          const ai = order.indexOf(a)
          const bi = order.indexOf(b)
          if (ai !== -1 && bi !== -1) return ai - bi
          if (ai !== -1) return -1
          if (bi !== -1) return 1
          return b - a
        })
      }
    } catch {}
  }
  set.add(currentFloor.value)
  return [...set].sort((a, b) => b - a)
})

// 底图不透明度 + 底图变换(平移/缩放),均在楼层配置内,前端自行解析
const floorPlanOpacity = ref(1)
const floorPlanImg = ref({ x: 0, y: 0, k: 1 })
watch(
  [() => houses.value, currentHouseId, currentFloor],
  () => {
    const h = currentHouse.value
    let v = 1
    let img = { x: 0, y: 0, k: 1 }
    if (h && h.floorPlans) {
      try {
        const cfg = floorPlansOf(h)[currentFloor.value]
        v = cfg?.opacity ?? 1
        if (cfg?.img) img = { ...cfg.img }
      } catch {}
    }
    floorPlanOpacity.value = v
    floorPlanImg.value = img
  },
  { immediate: true },
)
const saveOpacity = async (val) => {
  const house = currentHouse.value
  const floorPlans = floorPlansOf(house)
  const cur = floorPlans[currentFloor.value] || {}
  floorPlans[currentFloor.value] = { ...cur, opacity: val }
  const json = JSON.stringify(floorPlans)
  await itemApi.saveFloorPlans(currentHouseId.value, json)
  // 回写本地(否则切层回来 watch 从旧 floorPlans 解析,opacity 回退)
  if (house) house.floorPlans = json
}
const onSaveImageTransform = async (img) => {
  const house = currentHouse.value
  const floorPlans = floorPlansOf(house)
  const cur = floorPlans[currentFloor.value] || {}
  floorPlans[currentFloor.value] = { ...cur, img }
  const json = JSON.stringify(floorPlans)
  await itemApi.saveFloorPlans(currentHouseId.value, json)
  // 回写本地(否则切层回来 watch 从旧 floorPlans 解析,底图位置回退)
  if (house) house.floorPlans = json
  floorPlanImg.value = { ...img }
}

// ---- 数据加载 ----
/** 房子显示名:协作共享来的房子追一句「共享自 X」,免得和自家房子同名混在一起 */
const houseLabel = (house) =>
  house?.shared ? `${house.name} · ${t('item.sharedFrom', { family: house.ownerFamilyName || '-' })}` : house?.name || ''
let housesSeq = 0
const loadHouses = async () => {
  if (!userStore.isLoggedIn) return
  const seq = ++housesSeq
  housesLoading.value = !houses.value.length
  housesFailed.value = false
  let data
  try {
    data = await itemApi.houses()
  } catch {
    if (alive && seq === housesSeq) housesFailed.value = !houses.value.length
    return
  } finally {
    if (alive && seq === housesSeq) housesLoading.value = false
  }
  if (!alive || seq !== housesSeq) return
  houses.value = data
  if (!houses.value.some((h) => h.id === currentHouseId.value)) {
    currentHouseId.value = houses.value[0]?.id ?? null
    currentFloor.value = defaultFloorOf(houses.value[0])
    loadFloorPlan()
  }
  loadRooms()
}
// 默认楼层:有 1 楼选 1 楼;没有 1 楼(纯地下/跳层编号)选最高层。
// 楼层来源 = floorPlans JSON 键 ∪ 房间 floor(房间可能未进楼层配置)。
const defaultFloorOf = (house) =>
  pickDefaultFloor(
    house?.floorPlans,
    rooms.value.filter((r) => r.houseId === house?.id).map((r) => r.floor),
  )
const loadRooms = async () => {
  rooms.value = await itemApi.rooms(props.roomHouseFilter)
  // 默认楼层兜底:loadHouses 阶段 rooms 还没到位,默认层只按 floorPlans 键计算,
  // 会漏掉"房间存在但楼层不在楼层配置里"的 1 楼;房间到位后重算一次(用户手动切过层则不覆盖)。
  if (!defaultFloorDone && !floorTouched.value && currentHouseId.value) {
    defaultFloorDone = true
    const house = currentHouse.value
    const nf = defaultFloorOf(house)
    if (nf !== currentFloor.value) {
      currentFloor.value = nf
      await loadFloorPlan()
    }
  }
  loadFurnitures()
  loadItems()
}
const loadFurnitures = async () => {
  furnitures.value = await itemApi.furnitures(props.roomFilter)
  if (props.tab === 'items') loadItems()
}
const loadItems = async () => {
  items.value = await itemApi.list({ keyword: props.keyword || undefined })
}

let floorPlanSeq = 0
const loadFloorPlan = async () => {
  const seq = ++floorPlanSeq
  const key = planKey.value
  failedPlan.value = null
  if (!currentHouseId.value) {
    loadedPlan.value = null
    floorPlan.value = { rooms: [], furnitures: [], items: [], imageUrl: null, scale: 100 }
    return false
  }
  try {
    const data = await itemApi.floorPlan(currentHouseId.value, currentFloor.value)
    if (!alive || seq !== floorPlanSeq || key !== planKey.value) return false
    floorPlan.value = data
    loadedPlan.value = key
    return true
  } catch {
    // 同层刷新失败时由请求拦截器提示，保留已经打开的图；跨层失败绝不展示其他房间。
    if (alive && seq === floorPlanSeq && key === planKey.value && !planReady.value) failedPlan.value = key
    return false
  }
}

// 当前楼层是否已设计户型图:有底图,或任一房间画了形状(≥3 点)。
// 只录了房间/家具数据、没画形状时画布展示为空 + 引导编辑,而不是把无形状房间
// 的标签堆叠在原点;家具/物品一并隐藏(摆放按钮同步拦截),画完第一个房间即恢复展示。
const floorDesigned = computed(() => {
  const fp = floorPlan.value
  if (fp.imageUrl) return true
  return (fp.rooms || []).some((r) => {
    try {
      const g = JSON.parse(r.geometry || '[]')
      return Array.isArray(g) && g.length >= 3
    } catch {
      return false
    }
  })
})
// ---- 尺子持久化:存于楼层配置 floorPlans[floor].rulers(与底图/比例尺/不透明度同层) ----
// 当前层尺子(传给画布)
const currentRulers = computed(() => {
  const house = currentHouse.value
  if (!house || !house.floorPlans) return []
  try {
    const cfg = floorPlansOf(house)[currentFloor.value]
    return Array.isArray(cfg && cfg.rulers) ? cfg.rulers : []
  } catch {
    return []
  }
})
// 全部已保存尺子(跨房子/楼层,供角标列表展示与跳转)
const savedRulers = computed(() => {
  const out = []
  for (const h of houses.value) {
    const fp = floorPlansOf(h)
    for (const [fk, cfg] of Object.entries(fp)) {
      if (fk === 'floorOrder' || !cfg || !Array.isArray(cfg.rulers) || !cfg.rulers.length) continue
      const scale = cfg.scale || 100
      for (const r of cfg.rulers) {
        if (!r || !r.a || !r.b) continue
        out.push({
          id: r.id,
          houseId: h.id,
          houseName: h.name || '',
          floor: Number(fk),
          meters: (Math.hypot(r.b.x - r.a.x, r.b.y - r.a.y) / scale).toFixed(2),
        })
      }
    }
  }
  return out
})
// 写回某楼层 rulers(空数组则移除键),复用 saveFloorPlans 持久化
const updateFloorRulers = async (houseId, floor, rulers) => {
  const house = houses.value.find((h) => h.id === houseId)
  if (!house) return
  const fp = floorPlansOf(house)
  const next = { ...(fp[floor] || {}), rulers }
  if (!rulers || !rulers.length) delete next.rulers
  fp[floor] = next
  const json = JSON.stringify(fp)
  await itemApi.saveFloorPlans(houseId, json)
  house.floorPlans = json // 本地回写,currentRulers/savedRulers 即时刷新
}
const onSaveRulers = (rulers) => updateFloorRulers(currentHouseId.value, currentFloor.value, rulers)
// 跳转到尺子所在房子+楼层(保持编辑态),并居中聚焦该尺子
const jumpToRuler = async (r) => {
  rulerPopVisible.value = false
  listMode.value = false
  floorTouched.value = true
  if (currentHouseId.value !== r.houseId) currentHouseId.value = r.houseId
  if (currentFloor.value !== r.floor) currentFloor.value = r.floor
  if (!(await loadFloorPlan())) return
  await nextTick()
  canvasRef.value?.focusRuler(r.id)
}
// 删除单条尺子(跨层也可)
const deleteRuler = async (r) => {
  try {
    await ElMessageBox.confirm(t('item.rulerDeleteConfirm'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  } catch {
    return
  }
  const house = houses.value.find((h) => h.id === r.houseId)
  if (!house) return
  const fp = floorPlansOf(house)
  const cfg = fp[r.floor] || {}
  const rulers = Array.isArray(cfg.rulers) ? cfg.rulers.filter((x) => x.id !== r.id) : []
  await updateFloorRulers(r.houseId, r.floor, rulers)
  if (!savedRulers.value.length) rulerPopVisible.value = false
}
const onHouseChange = async () => {
  ++switchSeq
  floorTransition.value = { direction: 'down', phase: '' }
  floorTouched.value = true
  currentFloor.value = defaultFloorOf(currentHouse.value)
  await loadFloorPlan()
}
// PDF 底图:渲染第一页为 PNG 再上传(SVG image 不支持 PDF)
const pdfToImage = async (file) => {
  const pdfjs = await import('pdfjs-dist')
  const workerUrl = (await import('pdfjs-dist/build/pdf.worker.min.mjs?url')).default
  // 加版本查询:防 nginx 修 .mjs MIME 前浏览器按旧 content-type 缓存 worker(模块脚本 MIME 错即拒载)
  pdfjs.GlobalWorkerOptions.workerSrc = workerUrl + '?v=2'
  const buf = await file.arrayBuffer()
  const pdf = await pdfjs.getDocument({ data: buf }).promise
  const page = await pdf.getPage(1)
  const viewport = page.getViewport({ scale: 2 })
  const canvas = document.createElement('canvas')
  canvas.width = Math.min(viewport.width, 4000)
  canvas.height = Math.round(viewport.height * (canvas.width / viewport.width))
  await page.render({ canvasContext: canvas.getContext('2d'), viewport }).promise
  return new Promise((resolve) =>
    canvas.toBlob((b) => {
      resolve(new File([b], 'floor-plan.png', { type: 'image/png' }))
    }, 'image/png'),
  )
}
const uploadFloorPlan = async (file) => {
  try {
    const img = file.type === 'application/pdf' ? await pdfToImage(file) : file
    const data = await fileApi.upload(img)
    const house = currentHouse.value
    const floorPlans = floorPlansOf(house)
    const cur = floorPlans[currentFloor.value] || {}
    floorPlans[currentFloor.value] = { ...cur, imageUrl: data.url }
    await itemApi.saveFloorPlans(currentHouseId.value, JSON.stringify(floorPlans))
    ElMessage.success(t('common.success'))
    loadHouses()
    await loadFloorPlan()
    fitKey.value++
  } catch (e) {
    console.error(e)
  }
  return false
}
const onCalibrate = async (pxDist) => {
  try {
    const { value } = await ElMessageBox.prompt(t('item.calibratePrompt'), t('item.calibrate'), {
      inputValue: '1.0',
      closeOnClickModal: true,
    })
    const meters = Number(value)
    if (!Number.isFinite(meters) || meters <= 0) return
    const scale = pxDist / meters
    const house = currentHouse.value
    const floorPlans = floorPlansOf(house)
    const cur = floorPlans[currentFloor.value] || {}
    floorPlans[currentFloor.value] = { ...cur, scale }
    await itemApi.saveFloorPlans(currentHouseId.value, JSON.stringify(floorPlans))
    ElMessage.success(t('common.success'))
    tool.value = 'select'
    loadHouses()
    loadFloorPlan()
  } catch (e) {}
}
const onCalibrateConfirm = async (pxDist) => {
  try {
    const { value } = await ElMessageBox.prompt(t('item.calibratePrompt'), t('item.calibrate'), {
      inputValue: '1.0',
      closeOnClickModal: true,
    })
    const meters = Number(value)
    if (!Number.isFinite(meters) || meters <= 0) return
    const scale = pxDist / meters
    const house = currentHouse.value
    const floorPlans = floorPlansOf(house)
    const cur = floorPlans[currentFloor.value] || {}
    floorPlans[currentFloor.value] = { ...cur, scale }
    await itemApi.saveFloorPlans(currentHouseId.value, JSON.stringify(floorPlans))
    ElMessage.success(t('common.success'))
    tool.value = 'select'
    loadHouses()
    loadFloorPlan()
  } catch (e) {}
}
const onEditEdge = async (roomId, edgeIdx) => {
  const room = floorPlan.value.rooms.find((r) => r.id === roomId)
  if (!room) return
  let poly
  try {
    poly = JSON.parse(room.geometry || '[]')
  } catch {
    return
  }
  if (!validOutline(poly) || !poly[edgeIdx]) return
  const key = planKey.value
  const a = poly[edgeIdx]
  const b = poly[(edgeIdx + 1) % poly.length]
  const scale = floorPlan.value.scale || 100
  const curLen = Math.hypot(b.x - a.x, b.y - a.y) / scale
  const result = await ElMessageBox.prompt(
    t(isRectangle(poly) ? 'windowTools.rectangleLength' : 'item.edgeLenPrompt'),
    t('item.editEdgeLen'),
    {
      inputValue: curLen.toFixed(2),
      inputValidator: (value) => (Number.isFinite(Number(value) * scale) && Number(value) > 0) || t('windowTools.invalidLength'),
    },
  ).catch(() => null)
  if (!result || key !== planKey.value || savingEdit.value || result.value === curLen.toFixed(2)) return
  const moves = resizeEdge(poly, edgeIdx, Number(result.value) * scale)
  const saves = []
  for (const r of floorPlan.value.rooms) {
    let before
    try {
      before = r.id === roomId ? poly : JSON.parse(r.geometry || '[]')
    } catch {
      continue
    }
    if (!Array.isArray(before) || before.some((p) => !p)) continue
    const after = moveMatchingCorners(before, moves)
    if (after.some((p, i) => p !== before[i])) saves.push({ id: r.id, geometry: JSON.stringify(after) })
  }
  if (await onSaveRoomsBatch(saves)) ElMessage.success(t('common.success'))
}
const onDuplicateRoom = (roomId) => {
  const room = floorPlan.value.rooms.find((r) => r.id === roomId)
  if (!room) return
  let poly
  try {
    poly = JSON.parse(room.geometry || '[]')
  } catch {
    return
  }
  if (poly.length < 3) return
  const shifted = poly.map((p) => ({ x: p.x + 40, y: p.y + 40 }))
  roomDialogRef.value?.open({
    houseId: currentHouseId.value,
    name: `${room.name}${t('item.duplicateSuffix')}`,
    floor: currentFloor.value,
    note: room.note || '',
    _geometry: JSON.stringify(shifted),
  })
}
const switchFloor = async (f) => {
  floorTouched.value = true
  const seq = ++switchSeq
  const from = planKey.value
  if (f === currentFloor.value) {
    floorTransition.value = { direction: 'down', phase: '' }
    return
  }
  const direction = f > currentFloor.value ? 'up' : 'down'
  // Phase 1: exit animation (old content visible, 400ms)
  floorTransition.value = { direction, phase: 'exit' }
  await new Promise((r) => setTimeout(r, 420))
  if (!alive || seq !== switchSeq) return
  if (from !== planKey.value) {
    floorTransition.value = { direction, phase: '' }
    return
  }
  currentFloor.value = f
  const loaded = await loadFloorPlan()
  if (!alive || seq !== switchSeq) return
  floorTransition.value = { direction, phase: loaded ? 'enter' : '' }
  setTimeout(() => {
    if (alive && seq === switchSeq) floorTransition.value = { direction, phase: '' }
  }, 550)
}
const manageLevels = ref(false)
const levelBusy = ref(false)
async function openLevel(level) {
  manageLevels.value = false
  await switchFloor(level)
}
async function changeLevel(action) {
  if (levelBusy.value) return
  levelBusy.value = true
  try {
    await action()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') await loadHouses()
  } finally {
    levelBusy.value = false
  }
}
const addFloor = async () => {
  const house = currentHouse.value
  if (!house || history.busy.value) return
  const key = planKey.value
  const newFloor = Math.max(...floors.value) + 1
  const fp = floorPlansOf(house)
  fp[newFloor] = { scale: 100 }
  const json = JSON.stringify(fp)
  try {
    await itemApi.saveFloorPlans(house.id, json)
    if (!alive || key !== planKey.value) return
    house.floorPlans = json
    manageLevels.value = false
    currentFloor.value = newFloor
    floorTouched.value = true
    await loadFloorPlan()
    fitKey.value++
  } catch {
    ElMessage.error(t('windowTools.addFloorFailed'))
  }
}
// 楼层互换显示顺序(不改房间floor字段,只改floorPlans.floorOrder)
const swapFloor = async (a, b) => {
  if (a === b) return
  const house = currentHouse.value
  if (!house) return
  const fp = floorPlansOf(house)
  // 从 floors computed 推导完整楼层列表(包含所有层)
  const allFloors = [...floors.value]
  let order = fp.floorOrder || [...allFloors]
  // 确保 order 包含所有楼层
  allFloors.forEach((f) => {
    if (!order.includes(f)) order.push(f)
  })
  // 兼容:order 中有已不存在的楼层则移除
  order = order.filter((f) => allFloors.includes(f))
  const ai = order.indexOf(a)
  const bi = order.indexOf(b)
  if (ai === -1 || bi === -1) return
  ;[order[ai], order[bi]] = [order[bi], order[ai]]
  fp.floorOrder = order
  const json = JSON.stringify(fp)
  await itemApi.saveFloorPlans(house.id, json)
  house.floorPlans = json
}
const confirmDiscard = async () => {
  if (!editingPoints.value) return true
  try {
    await ElMessageBox.confirm(t('windowTools.discardOutline'), t('item.editFloorPlan'), {
      confirmButtonText: t('windowTools.discardDrawing'),
      cancelButtonText: t('windowTools.keepDrawing'),
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}
const toggleEdit = async () => {
  if (!userStore.isLoggedIn || savingEdit.value || !(await confirmDiscard())) return
  if (mode.value !== 'edit') clearSearch()
  mode.value = mode.value === 'edit' ? 'view' : 'edit'
  tool.value = 'select'
}
// 楼层改号:房间 floor 字段与 floorPlans 键/floorOrder 一体重映射(2楼→12楼、1楼→-1楼);
// 内联输入而非 ElMessageBox(全站 MessageBox 样式缺陷修复前弹窗不可见)
const renamingFloor = ref(null)
const renameValue = ref('')
const startRenameFloor = (f) => {
  renamingFloor.value = f
  renameValue.value = String(f)
  nextTick(() => document.querySelector('.fp-floor-input')?.focus())
}
const confirmRenameFloor = async (oldF) => {
  if (renamingFloor.value !== oldF) return
  const nf = Number(renameValue.value)
  if (!renameValue.value.trim() || !Number.isSafeInteger(nf) || nf < -2147483648 || nf > 2147483647)
    return ElMessage.warning(t('windowTools.floorRequired'))
  if (nf === oldF) {
    renamingFloor.value = null
    return
  }
  if (floors.value.includes(nf)) {
    ElMessage.error(t('item.floorRenameExists'))
    return
  }
  const house = currentHouse.value
  if (!house) return
  const fp = floorPlansOf(house)
  const fp2 = {}
  Object.keys(fp).forEach((k) => {
    if (k !== 'floorOrder') fp2[Number(k) === oldF ? String(nf) : k] = fp[k]
  })
  if (Array.isArray(fp.floorOrder)) fp2.floorOrder = fp.floorOrder.map((x) => (Number(x) === oldF ? nf : x))
  await itemApi.saveFloorPlans(house.id, JSON.stringify(fp2))
  // floorPlan.rooms 只含当前层的房间,改号必须按 houseId 拉全量房间再过滤迁移
  const allRooms = await itemApi.rooms(house.id)
  const rooms = allRooms.filter((r) => r.floor === oldF)
  await Promise.all(rooms.map((r) => itemApi.updateRoom(r.id, { floor: nf, note: r.note })))
  renamingFloor.value = null
  house.floorPlans = JSON.stringify(fp2)
  if (currentFloor.value === oldF) currentFloor.value = nf
  await loadRooms()
  await loadFloorPlan()
  ElMessage.success(t('item.floorRenamed', { n: rooms.length }))
}
// 删除楼层:房间复用 roomDelete 级联(家具进家具库/物品保留/散放物品清归属),floorPlans 移除该层键+floorOrder 同步;
// 最后一个楼层不可删(按钮已隐藏,此处兜底);删的是当前层则按默认楼层规则(有1楼选1楼,无1楼选最高层)落回剩余楼层
const deleteFloor = async (f) => {
  if (floors.value.length <= 1) return
  const house = currentHouse.value
  if (!house) return
  const allRooms = await itemApi.rooms(house.id)
  const floorRooms = allRooms.filter((r) => r.floor === f) // 不叫 rooms:遮蔽外层 rooms ref
  const msg = floorRooms.length
    ? t('item.floorDeleteConfirmRooms', { floor: f, n: floorRooms.length })
    : t('item.floorDeleteConfirm', { floor: f })
  await ElMessageBox.confirm(msg, t('common.warning'), { type: 'warning', closeOnClickModal: true })
  await Promise.all(floorRooms.map((r) => itemApi.removeRoom(r.id)))
  const fp = floorPlansOf(house)
  const fp2 = {}
  Object.keys(fp).forEach((k) => {
    if (k !== 'floorOrder' && Number(k) !== f) fp2[k] = fp[k]
  })
  if (Array.isArray(fp.floorOrder)) {
    const order = fp.floorOrder.filter((x) => Number(x) !== f)
    if (order.length > 1) fp2.floorOrder = order // 只剩一层无需显示顺序配置
  }
  const json = JSON.stringify(fp2)
  await itemApi.saveFloorPlans(house.id, json)
  house.floorPlans = json // 本地回写:defaultFloorOf/floors 从 floorPlans 解析
  rooms.value = rooms.value.filter((r) => !(r.houseId === house.id && r.floor === f)) // 本地同步被删房间,默认层计算不误判
  loadHouses() // 刷新 houses + rooms + furnitures + items(家具进库后侧栏/列表要更新)
  ElMessage.success(t('item.floorDeleted'))
  if (currentFloor.value === f) await switchFloor(defaultFloorOf(house))
}
const sizeOpen = ref(false)
const preset = ref(null)
async function selectTool(id) {
  if (tool.value !== id && !(await confirmDiscard())) return
  preset.value = null
  tool.value = id
}
function chooseTemplate(shape) {
  preset.value = shape
  tool.value = 'draw-rect'
}
watch(tool, () => {
  if (tool.value !== 'draw-rect') preset.value = null
})
const snapDrawing = ref(true)
const drawingRoom = computed(() => ['draw-poly', 'draw-rect'].includes(tool.value))
const drawTools = [
  { id: 'select', label: 'selectTool', icon: 'M4 3 20 12 13 14 10 21Z' },
  { id: 'draw-rect', label: 'rectTool', icon: 'M3 5H21V19H3Z' },
  { id: 'draw-poly', label: 'polyTool', icon: 'M3 5H13V10H21V20H3Z' },
]
// If refresh after an uncertain write fails, don't leave optimistic coordinates editable.
async function reconcilePlan() {
  const key = planKey.value
  const refresh = loadFloorPlan()
  const seq = floorPlanSeq
  if (!(await refresh) && alive && seq === floorPlanSeq && key === planKey.value) {
    loadedPlan.value = null
    failedPlan.value = key
  }
}
const history = usePlanHistory(
  planKey,
  (group, side, key) => {
    if (group.length === 1 && group[0].type === 'item') return itemApi.saveItemPlace(group[0].id, group[0][side])
    return itemApi.saveFloorGeometry(planPayload(group, side, key))
  },
  reconcilePlan,
)
const reshapeDraft = ref(null)
const reshaping = ref(false)
const savingEdit = computed(() => history.busy.value || levelBusy.value || reshaping.value)
const editingPoints = computed(() => tool.value === 'draw-poly' && !!(canvasRef.value?.draftCount || canvasRef.value?.canRestore))
const stepLabel = (redo) =>
  t(
    editingPoints.value
      ? redo
        ? 'windowTools.redoPoint'
        : 'windowTools.undoPoint'
      : redo
        ? 'windowTools.redoEdit'
        : 'windowTools.undoEdit',
  )
const canStep = (redo) =>
  editingPoints.value
    ? redo
      ? canvasRef.value.canRestore
      : !!canvasRef.value.draftCount
    : !history.busy.value && (redo ? history.canRedo.value : history.canUndo.value)
const stepEdit = (redo) => {
  if (savingEdit.value || !canStep(redo)) return
  if (editingPoints.value) canvasRef.value.stepDraft(redo)
  else {
    canvasRef.value?.cancelPending()
    history.step(redo)
  }
}
watch(planKey, () => {
  reshapeDraft.value = null
  canvasRef.value?.cancelPending()
  tool.value = 'select'
  sizeOpen.value = false
})
watch(sidebarTab, () => {
  tool.value = 'select'
})
const onSaveRoomsBatch = (list) => {
  // Check all rooms before committing a shared wall movement.
  if (list.some(({ geometry }) => !validOutline(JSON.parse(geometry)))) {
    ElMessage.warning(t('windowTools.invalidWall'))
    floorPlan.value.rooms = [...floorPlan.value.rooms]
    return false
  }
  const changes = []
  for (const { id, geometry } of list) {
    const room = floorPlan.value.rooms.find((r) => r.id === id)
    if (!room || room.geometry === geometry) continue
    changes.push({ type: 'room', id, before: room.geometry, after: geometry })
    room.geometry = geometry
  }
  return history.record(changes)
}
const onSaveRoomGeometry = (id, geometry) => onSaveRoomsBatch([{ id, geometry }])
const onSaveFurnitureGeometry = (id, data, prev) => {
  const f = floorPlan.value.furnitures.find((x) => x.id === id)
  if (!f) return
  const before = prev || { x: f.x, y: f.y, w: f.w, h: f.h, roomId: f.roomId }
  if (Object.keys(data).every((key) => before[key] === data[key])) return
  Object.assign(f, data)
  return history.record([{ type: 'furn', id, before, after: { ...data } }])
}
const onSaveItemPlace = (id, data, prev) => {
  if (!prev) return itemApi.saveItemPlace(id, data)
  return history.record([{ type: 'item', id, before: { ...prev }, after: { ...data } }])
}
const onSelectFurniture = (id) => {
  selectedFurnitureId.value = selectedFurnitureId.value === id ? null : id
}
// ---- 家具物品管理(编辑模式双击家具) ----
const onEditFurnitureItems = (fId) => furnItemsDialogRef.value?.open(fId)
async function resumeDrawing(points) {
  tool.value = 'draw-poly'
  await nextTick()
  canvasRef.value?.resumeOutline(points)
}
const onCreateRoom = (geometry) => {
  roomDialogRef.value?.open({
    houseId: currentHouseId.value,
    name: '',
    floor: currentFloor.value,
    note: '',
    _geometry: geometry,
    _drawing: true,
  })
  tool.value = 'select'
}
// 从画布拖放摆放库内家具:指定房间+精确坐标(未设计楼层拦截,避免摆到看不见的默认坐标)
const onPlaceFurnitureFromDrop = async ({ id, roomId, x, y }) => {
  if (!floorDesigned.value) return ElMessage.warning(t('item.noFloorPlanYet'))
  const f = furnitures.value.find((x) => x.id === id)
  if (!f) return
  const rid = roomId || floorPlan.value.rooms[0]?.id
  if (!rid) {
    ElMessage.warning(t('item.drawRoomFirst'))
    return
  }
  await itemApi.updateFurniture(f.id, { roomId: rid, name: f.name, type: f.type, note: f.note, x: x - 100, y: y - 50, w: 200, h: 100 })
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}
// ---- 预设家具拖入 ----
const onPresetDragStart = (e, p) => {
  e.dataTransfer.setData('text/furn-type', p.type)
  e.dataTransfer.effectAllowed = 'copy'
}
// 库内家具拖入画布:携带家具 id,drop 时走摆放逻辑
const onLibFurnDragStart = (e, f) => {
  e.dataTransfer.setData('text/furn-id', String(f.id))
  e.dataTransfer.effectAllowed = 'move'
}
const onCreateFurniture = async ({ type, roomId, x, y }) => {
  if (!roomId) {
    ElMessage.warning(t('item.dropInRoomFirst'))
    return
  }
  const preset = furnPresets.find((p) => p.type === type)
  const w = preset ? preset.w : 100
  const h = preset ? preset.h : 100
  const seq = furnitures.value.filter((f) => f.type === type).length + 1
  await itemApi.addFurniture({ roomId, name: `${type}${seq}`, type, x: x - w / 2, y: y - h / 2, w, h })
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}

// ---- 双击名称改名 ----
const onRenameRoom = async (id) => {
  const room = floorPlan.value.rooms.find((r) => r.id === id)
  if (!room) return
  try {
    const { value } = await ElMessageBox.prompt(t('item.renamePrompt'), t('item.editRoom'), {
      inputValue: room.name,
      closeOnClickModal: true,
    })
    if (!value || value === room.name) return
    await itemApi.updateRoom(id, { name: value, floor: room.floor, note: room.note })
    ElMessage.success(t('common.success'))
    loadRooms()
    loadFloorPlan()
  } catch (e) {}
}
const doRenameFurniture = async (id, name) => {
  const f = floorPlan.value.furnitures.find((x) => x.id === id) || furnitures.value.find((x) => x.id === id)
  if (!f || !name || name === f.name) return
  await itemApi.updateFurniture(id, { roomId: f.roomId, name, type: f.type, note: f.note, x: f.x, y: f.y, w: f.w, h: f.h })
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}
const onRenameFurniture = async (id) => {
  const f = floorPlan.value.furnitures.find((x) => x.id === id)
  if (!f) return
  try {
    const { value } = await ElMessageBox.prompt(t('item.renamePrompt'), t('item.editFurniture'), {
      inputValue: f.name,
      closeOnClickModal: true,
    })
    if (!value || value === f.name) return
    await doRenameFurniture(id, value)
  } catch (e) {}
}
// 侧栏家具名内联改名:点击名称变输入框,回车/失焦保存(不再弹对话框)
const startEditFurnName = (f) => {
  editingFurnId.value = f.id
  editingFurnName.value = f.name
  nextTick(() => furnNameInput?.focus())
}
const commitEditFurnName = async () => {
  const id = editingFurnId.value
  if (id == null) return
  editingFurnId.value = null
  const name = (editingFurnName.value || '').trim()
  await doRenameFurniture(id, name)
}

// ---- 裁剪(拆分)/ 粘合(合并) ----
function previewReshape(sources, targets) {
  if (savingEdit.value || reshapeDraft.value) return
  if (targets.some(({ poly }) => !validOutline(poly))) {
    ElMessage.warning(t('windowTools.invalidWall'))
    return
  }
  reshapeDraft.value = {
    houseId: currentHouseId.value,
    floor: currentFloor.value,
    sources: sources.map(({ id, geometry }) => ({ id, geometry })),
    targets,
  }
}
function onCutRoom({ roomId, a, b }) {
  const room = floorPlan.value.rooms.find((r) => r.id === roomId)
  if (!room) return
  const parts = splitPoly(JSON.parse(room.geometry), a.edgeIdx, a.point, b.edgeIdx, b.point)
  const names = new Set(floorPlan.value.rooms.map((r) => r.name))
  let seq = 1
  const targets = parts.map((poly) => {
    let name
    do {
      const suffix = String(seq++)
      name = room.name.slice(0, 50 - suffix.length) + suffix
    } while (names.has(name))
    return { name, poly }
  })
  previewReshape([room], targets)
}
function onGlueRooms({ roomAId, roomBId }) {
  const first = floorPlan.value.rooms.find((r) => r.id === roomAId)
  const second = floorPlan.value.rooms.find((r) => r.id === roomBId)
  if (!first || !second) return
  const poly = mergePolys(JSON.parse(first.geometry), JSON.parse(second.geometry))
  if (!poly) return ElMessage.warning(t('item.glueNoSharedEdge'))
  previewReshape([first, second], [{ name: (first.name + '-' + second.name).slice(0, 50), poly }])
}

async function saveReshape(targets) {
  if (!reshapeDraft.value || savingEdit.value) return
  const { houseId, floor, sources } = reshapeDraft.value
  reshaping.value = true
  try {
    await itemApi.reshapeRooms({ houseId, floor, sources, targets })
    ElMessage.success(t('common.success'))
  } catch {
    // The request interceptor reports the error. A lost response may follow a committed change.
  } finally {
    reshapeDraft.value = null
    tool.value = 'select'
    history.clear()
    if (alive && currentHouseId.value === houseId && currentFloor.value === floor) {
      await Promise.allSettled([loadRooms(), reconcilePlan()])
    }
    reshaping.value = false
  }
}

// ---- 搜索(关键词优先,无命中时 AI 语义找物兜底) ----
const searched = ref(false)
const searchSource = ref('') // 'keyword' | 'ai'
const aiSearching = ref(false)
const onSearch = () => runSearch(false)
const runSearch = async (restoring) => {
  if (!userStore.isLoggedIn) return
  const query = searchKeyword.value.trim()
  if (!query) {
    clearSearch()
    return
  }
  const seq = ++searchSeq
  if (focusedSearch.value) {
    searchMemory.submitted = query
    if (!restoring) searchMemory.selection = null
  }
  activeId.value = null
  locationKey.value = 'all'
  searchResults.value = []
  searched.value = false
  searchBusy.value = true
  searchFailure.value = aiSearching.value = false
  try {
    let rows = await itemApi.list({ keyword: query })
    if (seq !== searchSeq) return
    searchSource.value = 'keyword'
    if (!rows.length) {
      aiSearching.value = true
      const r = await itemApi.aiFind({ query }).catch(() => null)
      if (seq !== searchSeq) return
      rows = r?.matches || []
      if (rows.length) searchSource.value = 'ai'
    }
    searchResults.value = rows
    searched.value = true
    if (mapOpen.value && !restoring && mapped.value.length) {
      await showMap(mapped.value[0])
    } else if (!focusedSearch.value && rows.length) {
      await autoSwitchToHits()
      if (seq === searchSeq) await focusFirstHit()
    }
  } catch {
    if (seq === searchSeq) searchFailure.value = true
  } finally {
    if (seq === searchSeq) aiSearching.value = searchBusy.value = false
  }
}
// 搜索命中后实时定位:切到第一个命中的房子+楼层(命中楼层里有 1 楼优先 1 楼,
// 没有 1 楼取最高层),命中物品随即高亮+居中显示在户型图上,跨房子也直接切过去。
const autoSwitchToHits = async () => {
  floorTouched.value = true
  // floor/house_id 先判非空再 Number(Number(null)=0 会被当成 0 楼层)
  const hits = mapped.value
  if (!hits.length) return
  const targetHouse = Number(hits[0].house_id)
  const floorsWithHits = [...new Set(hits.filter((it) => Number(it.house_id) === targetHouse).map((it) => Number(it.floor)))]
  if (!floorsWithHits.length) return
  const target = floorsWithHits.includes(1) ? 1 : Math.max(...floorsWithHits)
  if (Number(currentHouseId.value) === targetHouse) {
    if (target !== currentFloor.value) await switchFloor(target)
    return
  }
  // 跨房子:直接切房+切层+重载(搜索定位走即时跳转,不走楼层切换动画;
  // 不触发 fitKey 适配,交给下方 focusFirstHit 直接定位到命中物品)
  currentHouseId.value = targetHouse
  currentFloor.value = target
  await loadFloorPlan()
}
// 搜索后放大居中到当前房子当前楼层的第一个命中物品
const focusFirstHit = async () => {
  await nextTick() // 等切房/切层后 floorPlan.items 传入画布再定位,避免读到旧楼层数据
  const hit = searchResults.value.find(
    (it) =>
      it.house_id != null &&
      it.floor != null &&
      Number(it.house_id) === Number(currentHouseId.value) &&
      Number(it.floor) === Number(currentFloor.value),
  )
  if (hit) focusHit(hit)
}
const focusHit = (it) => {
  activeId.value = it.id
  missingMarker.value = !canvasRef.value?.focusItem(it.id)
}
const clearSearch = () => {
  searchSeq++
  searchBusy.value = aiSearching.value = searchFailure.value = false
  if (focusedSearch.value) {
    searchMemory.submitted = ''
    searchMemory.selection = null
  }
  searchKeyword.value = ''
  activeId.value = null
  locationKey.value = 'all'
  searchResults.value = []
  searched.value = false
  searchSource.value = ''
}
const locateItem = async (it) => {
  floorTouched.value = true
  if (!canLocate(it)) return
  const seq = searchSeq
  if (currentHouseId.value !== Number(it.house_id)) {
    currentHouseId.value = Number(it.house_id)
  }
  if (it.floor != null) currentFloor.value = Number(it.floor)
  selectedFurnitureId.value = it.furniture_id || null
  if (!(await loadFloorPlan())) return
  await nextTick() // 等 floorPlan.items 传入画布再定位,避免读到旧楼层数据
  // 放大居中到命中物品(物品无锚点时画布内回退家具/房间中心)
  if (seq === searchSeq) focusHit(it)
}

const showMap = async (item) => {
  searchMemory.selection = item?.id ?? null
  if (!mapOpen.value) await router.push({ path: route.path, query: { ...route.query, view: 'map' } })
  if (item) await locateItem(item)
}
watch(
  () => [focusedSearch.value, mapOpen.value],
  async () => {
    if (focusedSearch.value && !mapOpen.value && userStore.isLoggedIn) {
      listMode.value = false
      mode.value = 'view'
      await nextTick()
      searchInput.value?.focus()
    }
  },
  { immediate: true },
)

// ---- AI 智能登记(自然语言放物:已有同名/别名物品更新位置,否则新增) ----
const aiDlg = ref(false)
const aiText = ref('')
const aiReply = ref('')
const aiPutting = ref(false)
const openAiRegister = () => {
  aiText.value = ''
  aiReply.value = ''
  aiDlg.value = true
}
const confirmAiPut = async () => {
  const text = aiText.value.trim()
  if (!text || aiPutting.value) return
  aiPutting.value = true
  try {
    const r = await itemApi.aiPut({ text })
    aiReply.value = r.reply
    ElMessage.success(r.reply)
    // 刷新列表与画布数据(登记后物品出现在对应楼层)
    await loadItems()
    await loadFloorPlan()
  } catch (e) {
    // AI 未配置/识别失败:拦截器已提示,保留输入便于修改重发
  } finally {
    aiPutting.value = false
  }
}

// ---- 语音输入:录音 → 转写 → 找物/放物(走 /ai/transcribe,当前家庭 ASR 模型) ----
const { recording: voiceRecording, start: voiceStart, stop: voiceStop } = useVoiceRecorder()
const voiceProcessing = ref(false)
let voiceTimer = null

const toggleVoiceSearch = async () => {
  if (voiceRecording.value) {
    await finishVoice('search')
    return
  }
  if (voiceProcessing.value) return
  await beginVoice('search')
}
const toggleVoicePut = async () => {
  if (voiceRecording.value) {
    await finishVoice('put')
    return
  }
  if (voiceProcessing.value) return
  await beginVoice('put')
}
const beginVoice = async (mode) => {
  try {
    await voiceStart()
    if (!alive) {
      await voiceStop()
      return
    }
    clearTimeout(voiceTimer)
    // 短语音场景 10s 自动结束兜底,防误触长时间录音
    voiceTimer = setTimeout(() => {
      if (voiceRecording.value) finishVoice(mode)
    }, 10000)
  } catch (e) {
    ElMessage.warning(t('item.voiceDenied'))
  }
}
const finishVoice = async (mode) => {
  clearTimeout(voiceTimer)
  if (!voiceRecording.value) return
  voiceProcessing.value = true
  try {
    const blob = await voiceStop()
    const file = new File([blob], 'voice.wav', { type: 'audio/wav' })
    const r = await aiApi.transcribe(file, null)
    if (!alive) return
    const text = (r.text || '').trim()
    if (!text) {
      ElMessage.warning(t('item.voiceEmpty'))
      return
    }
    if (mode === 'put') {
      aiText.value = text
      aiReply.value = ''
    } else if (classifyVoice(text) === 'put') {
      // 语音里是「放」语义:进 AI 登记弹窗预填,人工确认后再落库(放物会改数据)
      aiText.value = text
      aiReply.value = ''
      aiDlg.value = true
    } else {
      // 找物语义:切回户型图视图,复用关键词优先 + AI 找物兜底
      listMode.value = false
      searchKeyword.value = text
      await onSearch()
    }
  } catch (e) {
    // 转写失败/未配置:拦截器已 toast 提示,这里不再重复
  } finally {
    voiceProcessing.value = false
  }
}
// 意图分流:问位置(找/哪)→找物;放置动词(放/摆/搁/塞/挂)→放物;其余默认找物
const classifyVoice = (text) => {
  const t = text || ''
  if (/找|哪/.test(t)) return 'find'
  if (/放|摆|搁|塞|挂/.test(t)) return 'put'
  return 'find'
}

// ---- 旧 CRUD ----
const openItem = (row) => {
  itemDialogRef.value?.open(
    row
      ? {
          id: row.id,
          houseId: row.house_id,
          roomId: row.room_id,
          furnitureId: row.furniture_id,
          name: row.name,
          aliases: row.aliases,
          position: row.position,
          image_url: row.image_url,
          type: row.type,
          quantity: row.quantity != null ? Number(row.quantity) : null,
          unit: row.unit,
          note: row.note,
          storedAt: row.stored_at || '',
          shelfLife: row.shelf_life != null ? Number(row.shelf_life) : null,
          shelfLifeUnit: row.shelf_life_unit || '',
          visibility: row.visibility || 'FAMILY',
        }
      : {
          houseId: null,
          roomId: null,
          furnitureId: null,
          name: '',
          aliases: '',
          position: '',
          image_url: '',
          type: 'OTHER',
          quantity: null,
          unit: '',
          note: '',
          visibility: 'FAMILY',
        },
  )
}
const removeItem = async (row) => {
  await ElMessageBox.confirm(t('item.deleteItemConfirm'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  await itemApi.remove(row.id)
  ElMessage.success(t('common.success'))
  loadItems()
}

const openRoom = async (row) => {
  if (!houses.value.length) await loadHouses()
  roomDialogRef.value?.open(
    row
      ? { id: row.id, houseId: row.houseId, name: row.name, floor: row.floor, note: row.note }
      : { houseId: props.roomHouseFilter || currentHouseId.value, name: '', floor: currentFloor.value, note: '' },
  )
}
const onRoomSaved = ({ floor, houseId }) => {
  if (houseId !== currentHouseId.value) {
    loadRooms()
    return
  }
  // 画在别的楼层时保存后自动切过去(楼层入口)
  if (floor != null && floor !== currentFloor.value) currentFloor.value = floor
  floorTouched.value = true
  loadRooms()
  reconcilePlan()
}
const removeRoom = async (row) => {
  await ElMessageBox.confirm(t('item.deleteRoomMoveLib'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  history.clear()
  await itemApi.removeRoom(row.id)
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}
const batchDeleteRooms = async () => {
  if (!selectedRoomIds.value.length) return
  await ElMessageBox.confirm(t('item.deleteRoomMoveLib'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  for (const id of selectedRoomIds.value) {
    history.clear()
    await itemApi.removeRoom(id)
  }
  ElMessage.success(t('common.success'))
  roomSelectMode.value = false
  selectedRoomIds.value = []
  loadRooms()
  loadFloorPlan()
}

const openFurniture = (row) => {
  furDialogRef.value?.open(
    row
      ? { id: row.id, roomId: row.roomId, name: row.name, type: row.type, note: row.note }
      : { roomId: props.roomFilter || floorPlan.value.rooms[0]?.id || null, name: '', type: '衣柜', note: '' },
  )
}
const onFurSaved = () => {
  loadRooms()
  loadFloorPlan()
}
const removeFurniture = async (row) => {
  await ElMessageBox.confirm(t('item.deleteFurnitureConfirm'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  history.clear()
  await itemApi.removeFurniture(row.id)
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}
const unplaceFurniture = async (row) => {
  await ElMessageBox.confirm(t('item.unplaceFurnitureConfirm'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  history.clear()
  await itemApi.unplaceFurniture(row.id)
  ElMessage.success(t('common.success'))
  loadRooms()
  loadFloorPlan()
}

// ---- 物品多选 + 批量设置所属家具 ----
const toggleSelect = () => {
  selectMode.value = !selectMode.value
  if (!selectMode.value) selectedIds.value = []
}
const togglePick = (it) => {
  const i = selectedIds.value.indexOf(it.id)
  if (i >= 0) selectedIds.value.splice(i, 1)
  else selectedIds.value.push(it.id)
}
const openBatchFurniture = () => {
  if (!selectedIds.value.length) return ElMessage.warning(t('item.batchSelectFirst'))
  batchFurnDialogRef.value?.open()
}
const onBatchApplied = () => {
  selectedIds.value = []
  selectMode.value = false
  loadItems()
}

const openHouse = (row) => {
  houseDialogRef.value?.open(row ? { id: row.id, name: row.name, address: row.address } : { name: '', address: '' })
}
const removeHouse = async (row) => {
  // 共享来的房子属于对方家庭,只能由房主家庭删;列表里也不给入口,直接调也不走
  if (row?.shared) return
  await ElMessageBox.confirm(t('item.deleteHouseConfirm'), t('common.warning'), { type: 'warning', closeOnClickModal: true })
  await itemApi.removeHouse(row.id)
  ElMessage.success(t('common.success'))
  loadHouses()
}

watch(listMode, (v) => {
  if (!v) loadFloorPlan()
})
const onKeydown = (e) => {
  if (
    mode.value !== 'edit' ||
    savingEdit.value ||
    e.defaultPrevented ||
    e.isComposing ||
    e.target?.closest?.('input,textarea,select,[contenteditable=true],[role=dialog]') ||
    document.querySelector('.el-overlay:not([style*="display: none"]) [role=dialog]')
  )
    return
  if (e.key === 'Escape') {
    if (editingPoints.value) {
      selectTool('select')
      return
    }
    canvasRef.value?.cancelPending()
    tool.value = 'select'
    return
  }
  if (e.key === 'Enter' && tool.value === 'draw-poly' && !e.target?.closest?.('button')) {
    e.preventDefault()
    canvasRef.value?.finishPoly()
    return
  }
  const key = e.key.toLowerCase()
  if ((e.ctrlKey || e.metaKey) && ['z', 'y'].includes(key)) {
    e.preventDefault()
    stepEdit(key === 'y' || e.shiftKey)
  } else if (key === 'backspace' && editingPoints.value) {
    e.preventDefault()
    stepEdit(false)
  }
}
onMounted(() => {
  loadHouses().then(async () => {
    if (!alive || !focusedSearch.value || !searchMemory.submitted || searchMemory.query.trim() !== searchMemory.submitted) return
    await runSearch(true)
    const item = searchResults.value.find((row) => row.id === searchMemory.selection)
    if (alive && mapOpen.value && item && houses.value.some((h) => Number(h.id) === Number(item.house_id))) await locateItem(item)
  })
  window.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  alive = false
  searchSeq++
  clearTimeout(voiceTimer)
  window.removeEventListener('keydown', onKeydown)
  if (voiceRecording.value) voiceStop()
})

defineExpose({
  houses,
  rooms,
  furnitures,
  items,
  floorPlan,
  selectMode,
  selectedIds,
  loadHouses,
  loadRooms,
  loadFurnitures,
  loadItems,
  loadFloorPlan,
  openHouse,
  openRoom,
  openFurniture,
  openItem,
  openAiRegister,
  openBatchFurniture,
  removeHouse,
  removeRoom,
  removeFurniture,
  removeItem,
  toggleSelect,
  togglePick,
})
</script>

<style scoped>
.search-summary {
  padding: 18px;
  align-self: start;
  color: var(--color-text);
}

.result-filter {
  margin-top: 14px;
  width: 100%;
}
.search-summary article,
.map-current {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 0;
  border-top: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}
.search-summary article:first-of-type {
  margin-top: 14px;
}
.search-summary article > div,
.map-current > div {
  flex: 1;
  min-width: 0;
}
.search-summary article img {
  width: 44px;
  height: 44px;
  object-fit: cover;
  border-radius: 10px;
}
.search-summary p,
.map-current {
  font-size: 13px;
  line-height: 1.55;
  color: var(--color-text-secondary);
  margin: 5px 0;
}
.search-summary article.selected strong,
.search-summary article b,
.map-current strong {
  color: var(--color-brand);
}
.search-summary article b {
  font-size: 13px;
}
.search-summary article.selected {
  background: rgba(var(--color-brand-rgb), 0.07);
  border-radius: 10px;
  padding-inline: 8px;
}
.search-summary article .el-button {
  padding: 4px;
  white-space: normal;
  max-width: 76px;
  height: auto;
  min-height: 40px;
}
.map-current {
  padding: 10px 12px;
  grid-column: 1/-1;
}
.map-current .el-button {
  font-size: 22px;
  width: 40px;
  height: 40px;
}
@media (min-width: 900px) {
  .map-current {
    display: none;
  }
}
@media (max-width: 899px) {
  .search-summary {
    width: 100%;
    min-height: 0;
    overflow: auto;
  }
  .map-current {
    max-height: 30dvh;
    overflow: auto;
    flex-shrink: 0;
  }
  .search-map-preview,
  .search-summary.showing-map {
    display: none !important;
  }
}
@media (min-width: 900px) {
  :global(.fp-search-layout > .fp-topbar) {
    grid-column: 1 / -1;
  }
  :global(.fp-search-layout > .toolbar-holder) {
    display: none;
  }
  .search-summary {
    min-width: 0;
    max-height: 65dvh;
    overflow: auto;
  }
}
.fp-topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
}
.fp-level-picker {
  width: 88px;
  flex-shrink: 0;
}
.fp-topbar .edit-fit {
  padding: 0;
  width: 38px;
  height: 36px;
}
.current-level {
  font-weight: 600;
  white-space: nowrap;
  color: var(--color-text-secondary);
}
.save-state {
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.fp-sidebar[inert] {
  opacity: 0.64;
}
.fp-house {
  width: 180px;
}
.fp-search {
  width: 320px;
}
.fp-voice {
  flex-shrink: 0;
}
.fp-voice.recording {
  color: var(--color-brand-text);
  background: var(--color-danger, #e74c3c);
  border-color: var(--color-danger, #e74c3c);
  animation: fp-voice-pulse 1.2s ease-in-out infinite;
}
@keyframes fp-voice-pulse {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(231, 76, 60, 0.35);
  }
  50% {
    box-shadow: 0 0 0 6px rgba(231, 76, 60, 0);
  }
}
.fp-top-actions {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
.fp-main {
  position: relative;
  flex: 1;
  display: flex;
  overflow: hidden;
  border-radius: 14px;
}
.fp-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  color: var(--color-text);
}
.fp-status {
  gap: 12px;
  cursor: default;
  color: var(--color-text-secondary);
}
.fp-empty-plus {
  width: 96px;
  height: 96px;
  border: 2px dashed var(--color-brand);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48px;
  color: var(--color-brand);
}
.fp-empty-text {
  margin-top: 16px;
  font-size: 15px;
  color: var(--color-text-secondary);
}
.fp-guide {
  position: absolute;
  left: 50%;
  top: 42%;
  transform: translate(-50%, -50%);
  text-align: center;
  cursor: pointer;
  z-index: 4;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}
.fp-guide-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
}
.fp-guide-text {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.edit-small {
  display: none;
}
.fp-edit-strip,
.edit-actions,
.draft-info,
.draft-metrics,
.edit-actions button {
  display: flex;
  align-items: center;
  gap: 6px;
}
.fp-edit-strip {
  flex-wrap: wrap;
  padding: 6px 10px;
  justify-content: space-between;
  font-size: 13px;
  color: var(--color-text-secondary);
  flex-shrink: 0;
}
.edit-actions {
  max-width: 100%;
  overflow-x: auto;
  gap: 3px;
}
.fp-edit-strip button {
  flex-shrink: 0;
  cursor: pointer;
  border: none;
  background: transparent;
  color: var(--color-text);
  font: inherit;
  border-radius: 8px;
  min-height: 36px;
  padding: 0 10px;
}
.fp-edit-strip button:hover:not(:disabled),
.fp-edit-strip button[aria-pressed='true'] {
  color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.12);
}
.fp-edit-strip button:disabled {
  opacity: 0.42;
  cursor: default;
}
.fp-edit-strip .finish-shape {
  background: var(--color-brand);
  color: var(--color-card);
}
.size-small {
  display: none;
}
.fp-edit-strip .size-entry {
  background: rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-brand);
}
.tool-divider {
  height: 20px;
  border-left: 1px solid var(--color-border);
  margin-inline: 4px;
}
.edit-actions svg {
  width: 17px;
  height: 17px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.9;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.mirror {
  transform: scaleX(-1);
}
.draft-metrics {
  flex-wrap: wrap;
  font-variant-numeric: tabular-nums;
}
.draft-metrics b {
  color: var(--color-brand);
}
.draft-info [role='alert'] {
  color: var(--el-color-danger);
}
@media (max-width: 768px) {
  .edit-actions,
  .draft-info {
    width: 100%;
    justify-content: space-between;
  }
  .fp-edit-strip {
    padding: 4px;
    gap: 2px;
    font-size: 12px;
  }
  .fp-edit-strip button {
    min-height: 40px;
    padding-inline: 6px;
    min-width: 34px;
  }
  .draft-info > span {
    flex: 1;
  }
  .edit-actions button {
    gap: 3px;
  }
  .tool-divider {
    margin: 0;
  }
}
.fp-sidebar {
  width: 220px;
  flex-shrink: 0;
  border-right: 1px solid var(--color-border);
  background: var(--color-card);
  display: flex;
  flex-direction: column;
}
.fp-side-tabs {
  display: flex;
  border-bottom: 1px solid var(--color-border);
}
.fp-side-tab {
  flex: 1;
  text-align: center;
  padding: 10px 0;
  cursor: pointer;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.fp-side-tab.on {
  color: var(--color-text);
  font-weight: 600;
  border-bottom: 2px solid var(--color-brand);
}
.fp-side-body {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
}
.fp-tool-hint {
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-secondary);
  background: rgba(var(--color-brand-rgb), 0.09);
  border-radius: 8px;
  padding: 8px 10px;
  margin-bottom: 12px;
}
.fp-drag-hint {
  font-size: 11px;
  color: var(--color-text-secondary);
  margin-bottom: 6px;
}
.fp-tool-btn {
  width: 100%;
  margin-left: 0 !important;
  margin-bottom: 8px;
}
@media (max-width: 459px) {
  .edit-actions:lang(en) .draw-action span {
    display: none;
  }
}
@media (max-width: 350px) {
  .edit-actions:not(:lang(en)) .draw-action svg {
    display: none;
  }
}
.fp-tools {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 12px;
}
.fp-tools :deep(.el-button) {
  width: 100%;
  font-size: 12px;
  height: 36px;
  padding: 0;
}
.fp-tools :deep(.el-button + .el-button) {
  margin-left: 0;
}
.fp-tools :deep(.el-upload) {
  width: 100%;
  display: inline-flex;
}
.fp-tools .fp-ico {
  margin-inline-end: 5px;
}
.fp-ruler-btn {
  position: relative;
  width: 100%;
  height: 36px;
}
.fp-ruler-caret {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 13px;
  height: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--color-brand);
  border-radius: 3px 0 5px 0;
  cursor: pointer;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.22);
  z-index: 2;
}
.fp-ruler-caret svg {
  width: 7px;
  height: 6px;
  fill: var(--color-brand-text);
}
.fp-ico {
  width: 20px;
  height: 20px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.fp-side-head {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: var(--color-text-secondary);
  margin: 14px 0 6px;
  padding-top: 8px;
  border-top: 1px solid var(--color-border);
}
.fp-side-head:first-child {
  margin-top: 0;
  padding-top: 0;
  border-top: none;
}
.fp-presets {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 6px;
  margin: 8px 0 12px;
}
.fp-preset {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px 2px 6px;
  border: 1px dashed var(--color-border);
  border-radius: 8px;
  cursor: grab;
  background: var(--color-card-2);
}
.fp-preset:hover {
  border-color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.08);
}
.fp-preset:active {
  cursor: grabbing;
}
.fp-preset-ico {
  width: 22px;
  height: 22px;
  fill: none;
  stroke: var(--color-text-secondary);
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.fp-preset-name {
  font-size: 11px;
  color: var(--color-text);
}
.fp-opacity-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}
.fp-opacity-label {
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.fp-opacity-row :deep(.el-slider) {
  flex: 1;
}
.fp-side-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 6px 0;
  border-bottom: 1px dashed var(--color-border);
  min-height: 32px;
}
/* 家具类型图标(侧栏家具行名称前) */
.fp-side-furn-ico {
  width: 15px;
  height: 15px;
  flex-shrink: 0;
  fill: none;
  stroke: var(--color-text-secondary);
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.fp-side-name {
  font-size: 13px;
  color: var(--color-text);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fp-side-name-editable {
  cursor: text;
}
.fp-side-name-editable:hover {
  color: var(--color-brand);
  text-decoration: underline;
  text-underline-offset: 2px;
}
.fp-side-rename {
  flex: 1;
  min-width: 0;
}
.fp-side-furn {
  padding: 6px 0;
  border-bottom: 1px dashed var(--color-border);
}
/* 已摆放家具条目之间不显示分隔线(家具库列表仍保留) */
.fp-side-furn:not([draggable='true']) {
  border-bottom: none;
}
.fp-side-furn[draggable='true'] {
  cursor: grab;
}
.fp-side-furn[draggable='true']:active {
  cursor: grabbing;
}
.fp-side-furn .fp-side-row {
  padding: 0;
  border-bottom: none;
}
.fp-side-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 4px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.fp-side-room {
  color: var(--color-text-secondary);
  padding: 1px 8px;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.09);
  border: 1px solid rgba(var(--color-brand-rgb), 0.16);
  white-space: nowrap;
}
.fp-side-note {
  color: var(--color-text-secondary);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fp-side-count {
  white-space: nowrap;
}
.fp-side-icons {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.fp-side-icons :deep(.el-button) {
  padding: 5px 6px;
}
.fp-side-row :deep(.el-button + .el-button) {
  margin-left: 4px;
}
.fp-side-ok {
  color: var(--el-color-success);
}
.fp-floors {
  position: absolute;
  left: 12px;
  bottom: 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  z-index: var(--z-content);
}
.fp-topbar .edit-fit.manage-levels {
  width: auto;
  padding-inline: 9px;
  gap: 6px;
}
.fp-topbar .manage-levels .edit-wide {
  margin-left: 6px;
}
.level-line {
  display: flex;
  align-items: center;
  gap: 4px;
  padding-block: 6px;
  border-bottom: 1px solid var(--color-border);
}
.level-line .fp-floor,
.level-line .fp-floor-input {
  margin-right: auto;
  min-width: 50px;
  width: auto;
  max-width: 90px;
  height: 42px;
}
.level-line .fp-floor-input {
  width: 84px;
}
.floor-action {
  width: 40px;
  height: 42px;
  padding: 0;
  display: grid;
  place-items: center;
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: 8px;
  color: var(--color-text-secondary);
  font-size: 17px;
}
.floor-action:disabled {
  opacity: 0.3;
  cursor: default;
}
.floor-action:hover:not(:disabled) {
  background: rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-brand);
}
.floor-action.danger:hover:not(:disabled) {
  color: var(--color-danger);
}
.fp-floor {
  border: 0;
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.92);
  color: var(--color-text);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 13px;
  font-weight: 600;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.1);
  transition:
    background 0.15s,
    box-shadow 0.15s,
    transform 0.15s;
}
.fp-floor:hover {
  background: rgba(var(--color-card-rgb), 1);
  transform: translateY(-1px);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.16);
}
.fp-floor.on {
  background: var(--color-brand);
  color: var(--color-brand-text);
}
.fp-floor.on:hover {
  background: var(--color-brand-hover);
}
.fp-floor-input {
  width: 46px;
  height: 28px;
  border-radius: 8px;
  border: 1px solid var(--color-primary, var(--color-brand));
  background: rgba(var(--color-card-rgb), 0.95);
  color: var(--color-text);
  text-align: center;
  font-size: 12px;
  font-weight: 600;
}
.fp-fit {
  position: absolute;
  padding: 0;
  border: 0;
  right: 12px;
  bottom: 12px;
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.92);
  color: var(--color-text);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.1);
  transition:
    background 0.15s,
    box-shadow 0.15s,
    transform 0.15s;
  z-index: var(--z-content);
}
.fp-fit:hover {
  background: rgba(var(--color-card-rgb), 1);
  transform: translateY(-1px);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.16);
}
.fp-fit-ico {
  width: 18px;
  height: 18px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.fp-results {
  position: absolute;
  right: 60px;
  bottom: 12px;
  width: 260px;
  max-height: 50%;
  overflow-y: auto;
  background: rgba(var(--color-card-rgb), 0.96);
  border-radius: 12px;
  box-shadow: 0 3px 12px rgba(0, 0, 0, 0.12);
  padding: 10px;
  z-index: var(--z-content);
}
.fp-results-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
  margin-bottom: 8px;
}
.fp-src-tag {
  font-size: 11px;
  font-weight: 500;
  padding: 1px 8px;
  border-radius: 999px;
  margin-left: 6px;
  background: rgba(var(--color-brand-rgb), 0.08);
  color: var(--color-text-secondary);
  border: 1px solid var(--color-border);
}
.fp-src-tag.ai {
  background: rgba(120, 90, 40, 0.08);
  color: var(--color-accent, #a8483a);
  border-color: rgba(168, 72, 58, 0.25);
}
.fp-search-hint {
  font-size: 12px;
  color: var(--color-text-secondary);
  padding: 4px 2px;
}
.fp-result {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 8px;
  cursor: pointer;
}
.fp-result:hover {
  background: rgba(var(--color-brand-rgb), 0.1);
}
.fp-result.on {
  background: rgba(var(--color-brand-rgb), 0.18);
}
/* 搜索结果行头像 */
.fp-result-ava {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  object-fit: cover;
  flex-shrink: 0;
}
.fp-result-text {
  min-width: 0;
}
.fp-result-name {
  display: block;
  font-size: 13px;
  color: var(--color-text);
}
.fp-result-path {
  display: block;
  font-size: 11px;
  color: var(--color-text-secondary);
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fp-side-check {
  flex-shrink: 0;
  width: 16px;
  height: 20px;
  margin-right: 6px;
}
.fp-side-check.is-off {
  visibility: hidden;
}
.fp-side-check :deep(.el-checkbox__input) {
  margin-right: 0;
}
.fp-side-check :deep(.el-checkbox__label) {
  padding-left: 0;
}
/* 手机横屏可能宽于 768px，浮动操作始终跟随实际外壳避让聊天和底部导航。 */
.mobile-sub-content .fp-house {
  width: clamp(74px, 24vw, 180px);
}
.mobile-sub-content .fp-search {
  flex: 1;
  min-width: 0;
}
.mobile-sub-content .fp-voice {
  padding: 0;
  width: 44px;
}
.mobile-sub-content .fp-top-actions :deep(.el-button) {
  margin-left: 0;
  padding-inline: 10px;
}
.mobile-sub-content .fp-fit {
  top: 12px;
  left: 12px;
  right: auto;
  bottom: auto;
  width: 44px;
  height: 44px;
}
.mobile-sub-content .fp-results {
  right: 12px;
  bottom: 72px;
  max-width: calc(100% - 76px);
}
.mobile-sub-content .fp-floors {
  max-height: calc(100% - 76px);
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: none;
}
.mobile-sub-content .fp-floors > .fp-floor {
  flex-shrink: 0;
}
.mobile-sub-content .fp-floors .fp-floor {
  width: 44px;
  height: 44px;
}
@media (min-width: 769px) {
  .mobile-sub-content .fp-sidebar ~ .fp-fit {
    left: 232px;
  }
}
@media (max-height: 380px) {
  .mobile-sub-content .fp-floors {
    flex-direction: row;
    max-width: calc(100% - 94px);
    max-height: none;
    overflow: auto hidden;
  }
}
@media (max-width: 768px) {
  .fp-search {
    width: 140px;
  }
  .fp-sidebar {
    display: none;
  }

  .fp-level-picker {
    width: 70px;
  }
  .fp-topbar .el-button.edit-fit {
    width: 34px;
    margin: 0;
    padding: 0;
  }
  .fp-topbar:has(.edit-fit) .fp-house {
    flex: 1;
    min-width: 0;
  }
  .fp-topbar .save-state {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
  }
  .size-small {
    display: inline;
  }
  .edit-actions button svg {
    flex-shrink: 0;
  }
  .fp-topbar .edit-fit {
    width: 34px;
  }
  .fp-edit-btn {
    padding-inline: 10px;
    margin-left: 0;
  }
  .edit-wide {
    display: none;
  }
  .fp-edit-btn .edit-small {
    display: inline;
    font-size: 18px;
  }
  .fp-search {
    min-width: 0;
    flex: 1;
  }
  .fp-house {
    width: clamp(72px, 23vw, 130px);
  }
  .fp-topbar {
    gap: 5px;
    padding-inline: 4px;
  }
}
</style>
