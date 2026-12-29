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
  <el-dialog
    v-if="unknown"
    :model-value="unknown"
    :title="$t('windowTools.resultPending')"
    width="min(420px,92vw)"
    append-to-body
    :close-on-click-modal="false"
    :close-on-press-escape="false"
    :show-close="false"
  >
    <p role="status">{{ $t(retry ? 'windowTools.uncertainHint' : 'windowTools.pendingPlan') }}</p>
    <template #footer
      ><el-button type="primary" :loading="!retry" @click="resumeWrite">{{ $t('windowTools.retryReceipt') }}</el-button></template
    >
  </el-dialog>
  <div v-if="notice" role="alert" class="write-notice">
    <span>{{ $t('windowTools.' + notice) }}</span>
    <el-button type="primary" text :loading="reloading" @click="writes.reload(notice === 'confirmedOffline')">{{
      $t('windowTools.reloadPlan')
    }}</el-button>
  </div>
  <div v-else-if="revisionFocus && mode === 'edit'" class="write-notice changed-objects" role="status">
    <span>{{ $t('planStudio.changedObject', { name: revisionFocus.name, at: revisionIndex + 1, count: revisions.length }) }}</span>
    <el-button type="primary" text @click="showRevision">{{ $t('planStudio.locateChange') }}</el-button>
    <el-button v-if="revisions.length > 1" text @click="nextRevision">{{ $t('planStudio.nextChange') }}</el-button>
    <el-button text :aria-label="$t('common.close')" @click="revisions = []">×</el-button>
  </div>
  <!-- 顶栏 -->
  <PageToolbar root-class="fp-topbar" :holder-margin="0" :min-pin-width="660" always>
    <el-select
      v-if="houses.length && !listMode && (!focusedSearch || mapOpen)"
      v-model="currentHouseId"
      :filterable="houses.length > 8"
      :aria-label="$t('item.pickHouse')"
      :title="houseLabel(currentHouse)"
      :placeholder="$t('item.pickHouse')"
      class="fp-house"
      :disabled="savingEdit || drawingRoom || !!pendingFurniture"
      @change="onHouseChange"
    >
      <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
    </el-select>
    <template v-if="mode === 'edit'">
      <el-select
        v-if="floors.length > 1"
        :model-value="currentFloor"
        class="fp-level-picker"
        :disabled="drawingRoom || savingEdit || !!pendingFurniture"
        :aria-label="$t('windowTools.chooseFloor')"
        @change="switchFloor"
      >
        <el-option v-for="level in floors" :key="level" :label="level + 'F'" :value="level" />
      </el-select>
      <span v-else class="current-level">{{ currentFloor }}F</span>
      <el-button
        class="edit-fit manage-levels"
        :disabled="savingEdit || drawingRoom || !!pendingFurniture || !planReady"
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
      <span v-if="!notice && !reviewing && !unknown && (writes.busy.value || savedEdit)" class="save-state" role="status">{{
        $t(writes.busy.value && !savedEdit ? 'windowTools.savingPlanShort' : 'windowTools.saved')
      }}</span>
    </template>
    <strong v-else-if="listMode" class="fp-list-label">{{ $t('windowTools.managePlaces') }}</strong>
    <el-input
      v-else
      ref="searchInput"
      v-model="searchKeyword"
      :placeholder="$t(narrowSearch && !focusedSearch ? 'planStudio.find' : 'item.searchPh')"
      enterkeyhint="search"
      :aria-label="$t('item.searchPh')"
      clearable
      class="fp-search"
      :class="{ 'fp-search-on-map': mapOpen, 'fp-search-result': mapOpen && activeItem }"
      @keyup.enter="!$event.isComposing && onSearch()"
      @clear="clearSearch"
    >
      <template v-if="!narrowSearch || !mapOpen" #prefix
        ><el-icon><Search /></el-icon
      ></template>
    </el-input>
    <el-button
      v-if="focusedSearch && userStore.isLoggedIn"
      type="primary"
      :class="{ 'fp-map-action': mapOpen && narrowSearch }"
      :aria-label="$t('windowTools.find')"
      :title="$t('windowTools.find')"
      :disabled="!searchKeyword.trim()"
      @click="onSearch"
    >
      <el-icon v-if="mapOpen && narrowSearch"><Search /></el-icon>
      <template v-else>{{ $t('windowTools.find') }}</template>
    </el-button>
    <el-button
      v-if="mode !== 'edit' && !listMode"
      class="fp-voice"
      :disabled="!userStore.isLoggedIn"
      :class="{ recording: voiceRecording }"
      :title="voiceRecording ? $t('item.voiceStop') : $t('item.voiceSearch')"
      :aria-label="voiceRecording ? $t('item.voiceStop') : $t('item.voiceSearch')"
      :aria-pressed="voiceRecording"
      :loading="voiceProcessing"
      @click="toggleVoiceSearch"
    >
      <el-icon><Microphone /></el-icon>
    </el-button>
    <div class="fp-top-actions">
      <el-button
        v-if="focusedSearch"
        :class="{ 'fp-map-action': mapOpen && narrowSearch }"
        :aria-label="$t(mapOpen ? 'windowTools.backResults' : 'windowTools.browseMap')"
        :title="$t(mapOpen ? 'windowTools.backResults' : 'windowTools.browseMap')"
        @click="mapOpen ? returnResults() : showMap()"
      >
        <el-icon v-if="mapOpen && narrowSearch"><Back /></el-icon>
        <template v-else>{{ $t(mapOpen ? 'windowTools.backResults' : 'windowTools.browseMap') }}</template>
      </el-button>
      <el-button v-else-if="mode !== 'edit' && userStore.isLoggedIn" @click="toggleList">{{
        listMode ? $t('item.done') : $t(listOrigin ? 'windowTools.listReturn' : 'item.listView')
      }}</el-button>
      <el-button
        v-if="!focusedSearch && !listMode && houses.length && userStore.isLoggedIn"
        type="primary"
        class="fp-edit-btn"
        :aria-label="$t(mode === 'edit' ? 'item.done' : 'item.editFloorPlan')"
        :disabled="savingEdit || (!planReady && mode !== 'edit') || !supported"
        :title="
          !planReady
            ? failedPlan === planKey
              ? $t('common.loadFailed')
              : $t('common.loading')
            : !supported
              ? $t('windowTools.oldService')
              : ''
        "
        @click="toggleEdit"
      >
        <span class="edit-wide">{{ mode === 'edit' ? $t('item.done') : $t('item.editFloorPlan') }}</span
        ><span class="edit-small" aria-hidden="true">{{ mode === 'edit' ? '✓' : '✎' }}</span></el-button
      >
    </div>
  </PageToolbar>

  <section
    v-if="focusedSearch"
    ref="resultPane"
    class="card search-summary"
    @scroll.passive="saveOffset"
    :class="{ 'showing-map': mapOpen && (!searched || activeItem || locating) && !searchBusy && !searchFailure }"
    aria-live="polite"
  >
    <div class="summary-head">
      <strong
        >{{ $t('item.searchResults') }}<template v-if="searched"> · {{ visibleResults.length }}</template></strong
      >
      <span v-if="searchResults.length" class="fp-src-tag" :class="{ ai: searchSource === 'ai' }">{{
        $t(searchSource === 'ai' ? 'item.aiFindTag' : 'item.keywordTag')
      }}</span>
    </div>
    <p v-if="searchBusy">
      {{ $t(aiSearching ? 'item.aiSearching' : 'common.loading') }}
      <el-button v-if="aiSearching" text @click="stopSearch">{{ $t('windowTools.stopLooking') }}</el-button>
    </p>
    <p v-else-if="searchFailure">
      {{ $t(semanticFailure ? 'windowTools.semanticOffline' : 'windowTools.searchFailed') }}
      <el-button text @click="onSearch">{{ $t('common.retry') }}</el-button>
    </p>
    <div v-else-if="!searchResults.length" class="finder-empty">
      <svg viewBox="0 0 96 76" width="92" aria-hidden="true">
        <path d="M10 55V24L36 8L65 24V52H47V33H29V55ZM45 13V6H55V19" />
        <path d="M8 63h40M61 35h9M65 31v8" />
        <circle cx="67" cy="48" r="15" />
        <path d="M78 59l11 11" />
      </svg>
      <p>{{ searched ? $t('windowTools.resultNone', { q: submitted }) : $t('windowTools.query') }}</p>
      <el-button v-if="searched" type="primary" plain @click="openItem({ name: submitted.slice(0, 100) })">{{
        $t('item.addItem')
      }}</el-button>
      <el-button text @click="openAiRegister">{{ $t('windowTools.registerWords') }}</el-button>
    </div>
    <template v-if="searchResults.length">
      <div class="search-scopes" role="group" :aria-label="$t('windowTools.itemArea')">
        <button
          v-for="(label, filter) in { all: 'anyResult', house: 'thisHouse', unmarked: 'noPoint' }"
          :key="filter"
          :aria-pressed="searchArea === filter"
          :disabled="filter === 'house' && !currentHouseId"
          @click="filterArea(filter)"
        >
          {{ $t('windowTools.' + label) }}
        </button>
      </div>
      <el-select
        v-if="locations.length"
        :model-value="locationKey"
        @change="filterGroup"
        class="result-filter"
        :aria-label="$t('windowTools.filterLocation')"
      >
        <el-option value="all" :label="$t('windowTools.allLocations')" />
        <el-option v-for="group in locations" :key="group.key" :value="group.key" :label="group.label + ' · ' + group.count" />
      </el-select>
      <p v-if="!visibleResults.length">
        {{ $t('windowTools.filterNone') }} <el-button text @click="filterArea('all')">{{ $t('windowTools.resetFilters') }}</el-button>
      </p>
    </template>
    <article
      v-for="it in visibleResults"
      :key="it.id"
      :data-result="it.id"
      :class="{ selected: sameId(activeId, it.id) || sameId(pendingFocus, it.id) }"
    >
      <img
        v-if="it.image_url && !brokenImages.has(it.id)"
        :src="it.image_url"
        @error="brokenImages.add(it.id)"
        loading="lazy"
        :alt="it.name"
      />
      <span v-else class="result-icon" aria-hidden="true">
        <svg viewBox="0 0 24 24" width="23"><path d="M3 7l9-4 9 4v11l-9 4-9-4ZM3 7l9 4 9-4m-9 4v11M7.5 5l9 4V13" /></svg>
      </span>
      <div>
        <strong>{{ it.name }}</strong> <small class="accuracy">{{ $t('windowTools.' + levelCaption(it)) }}</small>
        <b v-if="it.position">{{ it.position }}</b>
        <p>{{ locationText(it) }}</p>
        <p v-if="sameId(pendingFocus, it.id)">{{ $t('windowTools.resultPendingLocation') }}</p>
        <p v-else-if="sameId(activeId, it.id) && missingMarker">{{ $t('windowTools.noMarker') }}</p>
      </div>
      <el-button text type="primary" :aria-label="resultAction(it) + ' ' + it.name" @click="openResult(it)">{{
        resultAction(it)
      }}</el-button>
    </article>
    <el-button v-if="searchResults.length && userStore.isLoggedIn" text class="result-register" @click="openAiRegister">{{
      $t('windowTools.registerWords')
    }}</el-button>
  </section>
  <div v-if="mapOpen && activeItem" class="card map-current" aria-live="polite">
    <el-button v-if="mapped.length > 1" circle :aria-label="$t('windowTools.prevItem')" @click="stepHit(-1)">‹</el-button>
    <div>
      <button
        class="map-current-toggle"
        :aria-expanded="!resultCompact"
        :title="$t(resultCompact ? 'windowTools.resultExpand' : 'windowTools.resultCollapse')"
        @click="resultCompact = !resultCompact"
      >
        <strong>{{ activeItem.name }}</strong> · {{ mapped.indexOf(activeItem) + 1 }} / {{ mapped.length }}
        <span aria-hidden="true">{{ resultCompact ? '⌄' : '⌃' }}</span>
      </button>
      <div v-if="!resultCompact">
        <b v-if="activeItem.position">{{ activeItem.position }} · </b>{{ locationText(activeItem) }}
      </div>
      <small v-if="missingMarker">{{ $t('windowTools.noMarker') }}</small>
    </div>
    <el-button v-if="mapped.length > 1" circle :aria-label="$t('windowTools.nextItem')" @click="stepHit(1)">›</el-button>
  </div>
  <div v-if="mode === 'edit' && !listMode && planReady" class="fp-edit-strip card" :inert="savingEdit">
    <div class="edit-actions" :lang="locale" role="group" :aria-label="$t('item.editFloorPlan')">
      <span class="sheet-total" v-if="!drawingRoom">
        {{ $t('planStudio.rooms', { n: floorStats.count }) }} · {{ floorStats.area }} m²
      </span>
      <button
        v-for="entry in drawTools"
        :key="entry.id"
        class="draw-action"
        :aria-label="$t('windowTools.' + entry.label)"
        :title="$t('windowTools.' + entry.label) + ' (' + entry.key + ')'"
        :aria-keyshortcuts="entry.key"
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
        class="step-button"
        :title="stepLabel(redo)"
        :aria-label="stepLabel(redo)"
        @click="stepEdit(redo)"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" :class="{ mirror: redo }"><path d="M9 4 3 10l6 6M4 10h10a7 7 0 0 1 7 7v2" /></svg>
        <span>{{ stepLabel(redo) }}</span>
      </button>
    </div>
    <div v-if="!drawingRoom" class="extra-actions">
      <button v-if="canRestoreShape && tool === 'select'" class="undo-reshape" @click="undoReshape">{{ $t(undoShapeLabel) }}</button>
      <button v-if="tool !== 'select'" @click="selectTool('select')">{{ $t('windowTools.stopTool') }}</button>
      <button v-else :aria-pressed="dimensions" class="dim-switch" @click="dimensions = !dimensions">
        {{ $t('windowTools.dimensions') }}
      </button>
      <button v-if="tool === 'select'" class="snap-switch" :aria-pressed="snapDrawing" @click="snapDrawing = !snapDrawing">
        {{ $t('windowTools.snapTool') }}
      </button>
      <button :aria-label="$t('windowTools.zoomOut')" @click="canvasRef?.zoomBy(1 / 1.2)">−</button>
      <button :aria-label="$t('windowTools.zoomIn')" @click="canvasRef?.zoomBy(1.2)">+</button>
      <button
        v-if="!pendingFurniture"
        class="drawer-switch"
        :aria-label="$t('windowTools.tools')"
        :aria-pressed="drawer"
        @click="toggleTools"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 5h16v14H4zM4 12h16M9 8h6M9 16h6" /></svg>
        <span>{{ $t('windowTools.tools') }}</span>
      </button>
    </div>
    <div v-if="drawingRoom" class="draft-info">
      <span v-if="canvasRef?.draftWarning" role="alert">{{ $t('windowTools.' + canvasRef.draftWarning) }}</span>
      <span v-else-if="canvasRef?.rectFirst">{{ $t('windowTools.firstCorner') }}</span>
      <span v-else-if="preset">{{ $t('windowTools.shapeHelp') }}</span>
      <span v-else-if="canvasRef?.draftError" role="alert">{{ $t('windowTools.invalidShape') }}</span>
      <span v-else-if="canvasRef?.measurements || canvasRef?.draftCount" class="draft-metrics">
        <span v-if="canvasRef.draftCount">{{ $t('windowTools.vertexCount', { n: canvasRef.draftCount }) }}</span>
        <b>{{ canvasRef.measurements }}</b>
        <span v-if="canvasRef.closeDistance" class="closing-distance">{{
          $t('planStudio.distanceHome', { distance: canvasRef.closeDistance })
        }}</span>
      </span>
      <span v-else>{{ $t(tool === 'draw-poly' ? 'windowTools.polyHelp' : 'windowTools.freeDraw') }}</span>
      <button v-if="tool === 'draw-poly' && canvasRef?.draftCount" @click="segmentOpen = true">{{ $t('windowTools.segment') }}</button>
      <button
        v-if="tool === 'draw-poly'"
        class="finish-shape"
        :disabled="!(canvasRef?.draftCount >= 3) || !!canvasRef?.draftWarning"
        @click="canvasRef?.finishPoly()"
      >
        {{ $t('windowTools.closeShape') }}
      </button>
      <button :title="$t('windowTools.cancelDrawing')" :aria-label="$t('windowTools.cancelDrawing')" @click="selectTool('select')">
        ×
      </button>
    </div>
  </div>
  <SegmentDialog v-model="segmentOpen" @add="(m, deg) => canvasRef?.addSegment(m, deg)" />
  <RoomSizeDialog v-model="sizeOpen" @choose="chooseTemplate" />
  <!-- 户型图主视图 -->
  <div
    v-if="!listMode"
    class="fp-main"
    :inert="savingEdit || reviewClosing || floorTransition.phase === 'exit'"
    :class="{
      'search-map-preview': focusedSearch && !mapOpen,
      'has-inspector': inspector || pendingFurniture,
      'show-tools': drawer,
      'editing-plan': mode === 'edit',
    }"
  >
    <!-- 读取失败或尚未加载时，不引导重复创建房屋。 -->
    <div v-if="housesFailed || failedPlan === planKey" class="fp-empty fp-status" role="alert">
      <span>{{ $t('common.loadFailed') }}</span>
      <el-button type="primary" @click="housesFailed ? loadHouses() : loadFloorPlan()">{{ $t('common.retry') }}</el-button>
    </div>
    <div v-else-if="housesLoading || (houses.length && !planReady)" class="fp-empty fp-status" role="status">
      {{ $t('common.loading') }}
    </div>
    <div v-else-if="!houses.length" class="fp-empty fp-status">
      <span class="fp-empty-text">{{ $t('windowTools.firstHouseHelp') }}</span>
      <el-button type="primary" @click="openHouse()"><span aria-hidden="true">＋</span>{{ $t('windowTools.firstHouse') }}</el-button>
    </div>

    <template v-else>
      <nav v-if="mode === 'edit'" :aria-label="$t('windowTools.tools')" class="studio-rail">
        <button
          v-for="entry in drawTools"
          :key="entry.id"
          class="draw-action"
          :aria-keyshortcuts="entry.key"
          :title="$t('windowTools.' + entry.label) + ' (' + entry.key + ')'"
          :aria-pressed="tool === entry.id"
          @click="entry.id === 'select' && tool === 'select' ? pick(null) : selectTool(entry.id)"
        >
          <svg viewBox="0 0 24 24"><path :d="entry.icon" /></svg>{{ $t('windowTools.' + entry.label) }}
        </button>
        <button v-if="tool === 'select'" class="size-entry" :aria-label="$t('windowTools.sizeRoom')" @click="sizeOpen = true">
          <svg viewBox="0 0 24 24"><path d="M3 15 15 3l6 6L9 21zM7 11l3 3m0-6 2 2m1-5 3 3" /></svg>{{ $t('windowTools.sizeShort') }}
        </button>
        <button
          :disabled="drawingRoom || !!pendingFurniture"
          :aria-pressed="!inspector && sidebarTab === 'furnitures' && tool === 'select'"
          @click="openPalette('furnitures')"
        >
          <svg viewBox="0 0 24 24"><path d="M5 11V7q0-3 3-3h8q3 0 3 3v4M3 17h18V11q-3-3-4 1v2H7v-2q-1-4-4-1zM6 17v3m12-3v3" /></svg
          >{{ $t('item.furnitures') }}
        </button>
        <button :disabled="drawingRoom || !!pendingFurniture" @click="openPalette('rooms')">
          <svg viewBox="0 0 24 24"><path d="M4 5h16v14H4zM4 12h16M9 8h6M9 16h6" /></svg>{{ $t('windowTools.tools') }}
        </button>
      </nav>
      <div v-if="mode === 'edit'" class="fp-sidebar" :inert="drawingRoom || !!pendingFurniture">
        <div class="fp-side-tabs">
          <button v-if="drawer" class="close-tools" :aria-label="$t('common.close')" @click="drawer = false">×</button>
          <div v-a11y-click :class="['fp-side-tab', { on: sidebarTab === 'rooms' }]" @click="sidebarTab = 'rooms'">
            {{ $t('item.rooms') }}
          </div>
          <div v-a11y-click :class="['fp-side-tab', { on: sidebarTab === 'furnitures' }]" @click="sidebarTab = 'furnitures'">
            {{ $t('item.furnitures') }}
          </div>
        </div>
        <div class="fp-side-body">
          <div class="touch-helpers">
            <button :aria-pressed="dimensions" @click="dimensions = !dimensions">{{ $t('windowTools.dimensions') }}</button>
            <button v-if="tool === 'select'" class="snap-switch" :aria-pressed="snapDrawing" @click="snapDrawing = !snapDrawing">
              {{ $t('windowTools.snapTool') }}
            </button>
            <button :aria-label="$t('windowTools.zoomOut')" @click="canvasRef?.zoomBy(1 / 1.2)">−</button>
            <button :aria-label="$t('windowTools.zoomIn')" @click="canvasRef?.zoomBy(1.2)">+</button>
          </div>
          <!-- 房间 tab -->
          <template v-if="sidebarTab === 'rooms'">
            <el-button text type="primary" v-if="canRestoreShape" @click="undoReshape">{{ $t(undoShapeLabel) }}</el-button>
            <div class="fp-tool-hint">{{ $t(toolHintKey) }}</div>
            <div class="fp-tools">
              <!-- 裁剪:剪刀(与画布 hover 剪刀同款) -->
              <el-tooltip :content="$t('item.cutTip')" placement="top" :show-after="300">
                <el-button
                  :type="tool === 'cut' ? 'primary' : ''"
                  class="fp-tool-ico"
                  @click="selectTool(tool === 'cut' ? 'select' : 'cut')"
                >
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
                <el-button
                  :type="tool === 'glue' ? 'primary' : ''"
                  class="fp-tool-ico"
                  @click="selectTool(tool === 'glue' ? 'select' : 'glue')"
                >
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
                  @click="selectTool(tool === 'calibrate' ? 'select' : 'calibrate')"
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
                    @click="selectTool(tool === 'ruler' ? 'select' : 'ruler')"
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
                  @click="selectTool(tool === 'image' ? 'select' : 'image')"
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
              <el-slider
                :aria-label="$t('item.floorPlanOpacity')"
                v-model="floorPlanOpacity"
                :min="0.1"
                :max="1"
                :step="0.05"
                size="small"
                @change="saveOpacity"
              />
            </div>
            <div v-if="floorPlan.imageUrl" class="image-tools">
              <el-button text @click="patchLevel({ imageVisible: !imageVisible })">{{
                $t(imageVisible ? 'windowTools.hideBg' : 'windowTools.showBg')
              }}</el-button>
              <el-button text type="danger" @click="removeImage">{{ $t('windowTools.removeBg') }}</el-button>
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
              <el-select
                v-if="roomSelectMode && floors.length > 1"
                :model-value="null"
                @change="moveRooms"
                :disabled="!selectedRoomIds.length"
                :placeholder="$t('windowTools.floorMove')"
              >
                <el-option v-for="level in floors.filter((f) => f !== currentFloor)" :key="level" :value="level" :label="level + 'F'" />
              </el-select>
              <div v-for="r in floorPlan.rooms" :key="r.id" class="fp-side-row">
                <el-checkbox
                  v-if="roomSelectMode"
                  :model-value="selectedRoomIds.includes(r.id)"
                  :aria-label="r.name"
                  class="fp-side-check"
                  @change="(checked) => (selectedRoomIds = updateSelection(selectedRoomIds, r.id, checked))"
                />
                <button
                  class="fp-side-name select-side"
                  :title="r.name"
                  :aria-pressed="roomSelectMode ? selectedRoomIds.includes(r.id) : chosenRoom?.id === r.id"
                  :class="{ active: roomSelectMode ? selectedRoomIds.includes(r.id) : chosenRoom?.id === r.id }"
                  @click="selectSideRoom(r)"
                >
                  {{ r.name }}
                  <small v-if="unplacedRooms.includes(r)">{{ roomTargetLabels.get(r.id) }}</small>
                </button>
                <el-button v-if="!roomSelectMode && unplacedRooms.includes(r)" class="fp-existing" text @click="drawExisting(r)">{{
                  $t('windowTools.roomDraw')
                }}</el-button>
                <span v-if="!roomSelectMode" class="fp-side-icons">
                  <el-tooltip :content="$t('item.duplicate')" placement="top" :show-after="300">
                    <el-button size="small" text @click="onDuplicateRoom(r.id)"
                      ><el-icon><CopyDocument /></el-icon
                    ></el-button>
                  </el-tooltip>
                  <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
                    <el-button size="small" text type="danger" @click="removeRoom(r)"
                      ><el-icon><Delete /></el-icon
                    ></el-button>
                  </el-tooltip>
                </span>
              </div>
            </template>
          </template>
          <!-- 家具 tab(家具库已合并进来) -->
          <template v-else-if="sidebarTab === 'furnitures'">
            <div class="fp-side-head">{{ $t('item.furnPresets') }}</div>
            <div class="fp-tool-hint">{{ $t('windowTools.furnEg') }}</div>
            <div class="fp-presets">
              <button
                v-for="p in furnPresets"
                :key="p.type"
                class="fp-preset"
                draggable="true"
                @dragstart="onPresetDragStart($event, p)"
                @click="beginPlace(p)"
              >
                <svg viewBox="0 0 24 24" class="fp-preset-ico" aria-hidden="true">
                  <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(p.type)" :key="i" v-bind="pt.attrs" />
                </svg>
                <span class="fp-preset-name">{{ p.w ? presetName(p.type) : $t('windowTools.furnCustom') }}</span>
                <small v-if="p.w">{{ p.w }}×{{ p.h }} cm</small>
              </button>
            </div>
            <el-input v-model="furnitureQuery" clearable :prefix-icon="Search" :placeholder="$t('windowTools.furnShow')" />
            <template v-for="section in furnitureSections" :key="section.title">
              <div v-if="section.rows.length || !section.drawn" class="fp-side-head">
                {{ $t(section.title) }} · {{ section.rows.length }}
              </div>
              <div
                v-for="f in section.rows"
                :key="f.id"
                class="fp-side-furn"
                :draggable="!section.drawn"
                @dragstart="!section.drawn && onLibFurnDragStart($event, f)"
              >
                <div class="fp-side-row">
                  <svg viewBox="0 0 24 24" class="fp-side-furn-ico" aria-hidden="true">
                    <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(f.type)" :key="i" v-bind="pt.attrs" />
                  </svg>
                  <button
                    class="fp-side-name select-side"
                    :class="{ active: chosenFurniture?.id === f.id }"
                    :title="f.name"
                    @click="section.drawn ? selectFurn(f) : beginPlace(f)"
                  >
                    {{ f.name }}
                  </button>
                  <el-button text :aria-label="$t('common.edit')" @click="openFurniture(f)"
                    ><el-icon><Edit /></el-icon
                  ></el-button>
                </div>
                <div class="fp-side-meta">
                  <span class="fp-side-room"
                    >{{ furnRoomName(f) || presetName(f.type)
                    }}<template v-if="!section.drawn"> · #{{ f.id }}{{ f.note ? ' · ' + f.note : '' }}</template></span
                  >
                  <button v-if="!section.drawn" class="place-entry" @click="beginPlace(f)">{{ $t('windowTools.furnPlace') }}</button>
                  <span v-else-if="locked.includes(f.id)">{{ $t('windowTools.furnUnlock') }}</span>
                  <span v-else class="fp-side-count">{{ furnItemCount(f) }} {{ $t('item.itemsCount') }}</span>
                </div>
              </div>
            </template>
            <el-button text type="primary" class="fp-tool-btn" @click="openFurniture()">{{ $t('item.addFurniture') }}</el-button>
          </template>
        </div>
      </div>

      <!-- 画布 -->
      <SpaceView
        v-if="inScene"
        ref="sceneRef"
        :key="planKey"
        :plan="floorPlan"
        :floors="floors"
        :shared="!!currentHouse?.shared"
        :searching="focusedSearch || searchBusy || searched || searchFailure"
        :search-failure="searchFailure"
        :focused="focusedSearch"
        :results="visibleResults"
        :busy="searchBusy"
        :active-id="activeId"
        :initial-device="catalogReady ? deviceRequest : null"
        :resolve-device="openDeviceRoom"
        @back="closeScene"
        @floor="switchFloor"
        @reload="loadFloorPlan"
        @clear="clearSearch"
        @search="sceneSearch"
        @result="openResult"
      />
      <FloorPlanCanvas
        v-else
        ref="canvasRef"
        :layers="layers"
        :mode="mode"
        :tool="tool"
        :show-thumb="mode !== 'edit' && !focusedSearch && layers.miniMap"
        :snap-drawing="snapDrawing"
        :preset="preset"
        :rooms="floorPlan.rooms"
        :furnitures="floorDesigned ? floorPlan.furnitures : []"
        :items="floorDesigned ? floorPlan.items : []"
        :image-url="imageVisible && (layers.background || tool === 'image' || tool === 'calibrate') ? floorPlan.imageUrl : null"
        :opacity="floorPlanOpacity"
        :highlight-item-ids="highlightItemIds"
        :selected-furniture-id="selectedFurnitureId"
        :scale="floorPlan.scale || 100"
        :image-transform="floorPlanImg"
        :fit-key="fitKey"
        :rulers="currentRulers"
        :selection="selection"
        :revision-focus="revisionFocus"
        :isolated="isolated"
        :dimensions="mode === 'edit' ? dimensions : layers.dimensions"
        :locked="locked"
        :room-preview="roomPreview"
        :placement="placement"
        @point-at="placePoint"
        @pick="pick"
        @transform-room="transform"
        @save-furniture="onSaveFurnitureGeometry"
        @open-pins="(id, ids) => furnItemsDialogRef?.open(id, ids)"
        @create-room="onCreateRoom"
        @create-furniture="onCreateFurniture"
        @select-furniture="onSelectFurniture"
        @edit-furniture-items="onEditFurnitureItems"
        @calibrate="onCalibrate"
        @calibrate-confirm="onCalibrateConfirm"
        @delete-furniture="(id) => unplaceFurniture({ id })"
        @rename-room="onRenameRoom"
        @rename-furniture="onRenameFurniture"
        @cut-room="onCutRoom"
        @glue-rooms="onGlueRooms"
        @save-image-transform="onSaveImageTransform"
        @place-furniture="onPlaceFurnitureFromDrop"
        @save-rulers="onSaveRulers"
        :floor-transition="floorTransition"
      >
        <PlanLayers
          v-if="(mode === 'view' && floorDesigned) || (mode === 'edit' && tool === 'select' && !inspector && !drawer)"
          v-model="layers"
          :editing="mode === 'edit'"
          :show-scene="mode === 'view' && floorDesigned"
          @scene="openScene"
          @fit="canvasRef?.fit()"
        />
      </FloorPlanCanvas>

      <FurnitureInspector
        v-if="pendingFurniture || (inspector && chosenFurniture)"
        v-model:draft="pendingFurniture"
        :key="pendingFurniture ? 'place' : chosenFurniture?.id"
        :furn="chosenFurniture"
        :room="floorPlan.rooms.find((r) => r.id === chosenFurniture?.roomId)"
        :scale="scale"
        :floors="floors"
        :floor="currentFloor"
        :placement="placement"
        :types="furnitureTypes"
        :facing="floorPlan.capabilities?.includes('FACING')"
        :preset-name="presetName"
        :count="chosenFurniture ? furnItemCount(chosenFurniture) : 0"
        :locked="locked.includes(chosenFurniture?.id)"
        @adjust="beginPlace(chosenFurniture)"
        @nudge="nudgeFurniture"
        @level="moveToFloor"
        @confirm="confirmPlace"
        @close="pendingFurniture ? finishPlace() : pick(null)"
        @lock="toggleLock(chosenFurniture.id)"
        @contents="onEditFurnitureItems(chosenFurniture.id)"
        @edit="openFurniture(chosenFurniture)"
        @record="recordHere(chosenFurniture.roomId, chosenFurniture.id)"
        @unplace="unplaceFurniture(chosenFurniture)"
        @remove="removeFurniture(chosenFurniture)"
      />
      <RoomInspector
        v-if="inspector && chosenRoom"
        :key="chosenRoom.id"
        :room="chosenRoom"
        :selected="selection"
        :scale="scale"
        :rooms="floorPlan.rooms"
        :furnitures="floorPlan.furnitures"
        v-model:isolated="isolated"
        @pick="pick"
        @transform="transform"
        @preview="roomPreview = $event"
        @nudge="moveRoom"
        @again="selectTool('draw-rect')"
        :can-design="floorPlan.capabilities?.includes('ROOM_DESIGN')"
        @design="designRoom"
        @rename="openRoom(chosenRoom)"
        @copy="onDuplicateRoom(chosenRoom.id)"
        @clear="clearOutline(chosenRoom)"
        @record="recordHere(chosenRoom.id)"
      />
      <!-- 空楼层/未设计引导:无房间,或只录了房间数据还没画户型图(有底图或任一房间有形状才算已设计) -->
      <section
        v-if="!inScene && !floorDesigned && mode !== 'edit' && !focusedSearch && userStore.isLoggedIn"
        class="fp-guide"
        :aria-label="$t('item.editFloorPlan')"
      >
        <div class="fp-guide-title">{{ floorPlan.rooms.length ? $t('item.undesignedTitle') : $t('item.emptyFloorRoomsTitle') }}</div>
        <div class="fp-guide-text">{{ floorPlan.rooms.length ? $t('item.undesignedText') : $t('item.emptyFloorRoomsText') }}</div>
        <div v-if="supported" class="fp-guide-actions">
          <button type="button" class="start-room" @click="startSheet('draw')">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="drawTools[1].icon" /></svg>{{ $t('planStudio.drawFirst') }}
          </button>
          <button type="button" @click="startSheet('size')">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 15 15 3l6 6L9 21zM7 11l3 3m0-6 2 2m1-5 3 3" /></svg
            >{{ $t('planStudio.chooseSize') }}
          </button>
          <button type="button" @click="sheetInput?.click()">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 15v5h18v-5M12 15V3m-6 6 6-6 6 6" /></svg
            >{{ $t('planStudio.importSheet') }}
          </button>
          <input ref="sheetInput" type="file" accept="image/*,.pdf" hidden @change="startSheet('file', $event)" />
          <button v-if="unplacedRooms.length" type="button" @click="startSheet('existing')">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 20v-4L17 3l4 4L8 20zM14 6l4 4M12 20h9" /></svg
            >{{ $t('planStudio.selectExisting') }}
          </button>
        </div>
        <p v-else role="status">{{ $t('planStudio.mapReadOnly') }}</p>
      </section>

      <div v-if="!inScene && mode !== 'edit' && floors.length > 1" class="fp-floors" :class="{ compact: floors.length > 3 }">
        <select
          v-if="floors.length > 3"
          class="fp-floor-choice"
          :aria-label="$t('windowTools.chooseFloor')"
          :value="currentFloor"
          @change="switchFloor(Number($event.target.value))"
        >
          <option v-for="level in floors" :key="level" :value="level">{{ level }}F</option>
        </select>
        <template v-else>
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
        </template>
      </div>
      <!-- 搜索结果 -->
      <div v-if="!inScene && !focusedSearch && searchResults.length" class="fp-results">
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
          @click="openResult(it)"
        >
          <img
            v-if="it.image_url && !brokenImages.has(it.id)"
            :src="it.image_url"
            @error="brokenImages.add(it.id)"
            class="fp-result-ava"
            :alt="it.name || ''"
          />
          <div class="fp-result-text">
            <strong class="fp-result-name">{{ it.name }}</strong>
            <small>{{ $t('windowTools.' + levelCaption(it)) }}</small>
            <span v-if="it.position">{{ it.position }}</span>
            <span class="fp-result-path">{{ locationText(it) }}</span>
          </div>
        </div>
      </div>
      <div v-else-if="!inScene && !focusedSearch && searchFailure" class="fp-results fp-search-hint">
        {{ $t(semanticFailure ? 'windowTools.semanticOffline' : 'windowTools.searchFailed') }}
        <el-button text @click="onSearch">{{ $t('common.retry') }}</el-button>
      </div>
      <!-- 关键词无命中 → AI 语义找物兜底(俗称/别名/自然语言) -->
      <div v-else-if="!inScene && !focusedSearch && aiSearching" class="fp-results fp-search-hint">
        {{ $t('item.aiSearching') }} <el-button text @click="stopSearch">{{ $t('windowTools.stopLooking') }}</el-button>
      </div>
      <div v-else-if="!inScene && !focusedSearch && searched" class="fp-results fp-search-hint">{{ $t('item.noResults') }}</div>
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
      <el-input-number
        v-model="newFloor"
        :aria-label="$t('windowTools.floorToAdd')"
        :controls="false"
        :precision="0"
        style="width: 72px; margin-right: 6px"
      /><el-button class="level-new" :loading="levelBusy" @click="changeLevel(addFloor)">+ {{ $t('windowTools.newFloor') }}</el-button>
      <el-button type="primary" :disabled="levelBusy" @click="manageLevels = false">{{ $t('item.done') }}</el-button>
    </template>
  </el-dialog>
  <div :key="contextEpoch" class="dialog-host">
    <JunctionDialog v-if="junction" :model="junction" :scale="scale" @choose="chooseWalls" />
    <RoomDesignDialog
      v-if="finishRoom"
      :room="finishRoom.room"
      :edge="finishRoom.edge"
      :scale="scale"
      :saving="savingEdit"
      @save="saveDesign"
      @close="finishRoom = null"
    />
    <AiRegisterDialog
      v-model="aiDlg"
      v-model:text="aiText"
      :houses="houses"
      :rooms="rooms"
      :furnitures="furnitures"
      :recording="voiceRecording"
      :processing="voiceProcessing"
      @voice="toggleVoicePut"
      @manual="openItem"
      @saved="history.clear()"
    />
    <el-dialog :model-value="!!viewing" append-to-body :title="viewing?.name" width="min(94vw,420px)" @close="viewing = null">
      <template v-if="viewing">
        <img
          v-if="viewing.image_url && !brokenImages.has(viewing.id)"
          class="record-photo"
          :src="viewing.image_url"
          :alt="viewing.name"
          @error="brokenImages.add(viewing.id)"
        />
        <p>
          <strong>{{ viewing.position || $t('windowTools.itemNoText') }}</strong>
        </p>
        <p>{{ locationText(viewing) }}</p>
        <p v-if="viewing.aliases">{{ $t('windowTools.otherNames') }} · {{ viewing.aliases }}</p>
        <p v-if="viewing.note" class="record-note">{{ viewing.note }}</p>
        <el-button v-if="canEditItem(viewing)" type="primary" @click="editRecord">{{ $t('windowTools.fixPlace') }}</el-button>
        <span v-else>{{ $t('windowTools.readItem') }}</span>
      </template>
    </el-dialog>
    <!-- 全局弹窗共用层级。柜内清单需先挂载，后续表单和标点窗依次在其上层。 -->
    <FurnItemsDialog
      ref="furnItemsDialogRef"
      :floor-plan="floorPlan"
      :allow-focus="mode === 'view' && !focusedSearch"
      @focus="showCabinetSpot"
      @add="(cabinet) => recordHere(cabinet.roomId, cabinet.id)"
      @edit="openItem"
      @edit-cabinet="openFurniture"
      @batch="batchInCabinet"
      @remove="removeItem"
    />
    <PlanImageDialog :key="planKey" ref="importRef" :name="currentHouse?.name" :floor="currentFloor" @uploaded="setBackground" />
    <ItemFormDialog
      ref="itemDialogRef"
      :houses="houses"
      :rooms="rooms"
      :furnitures="furnitures"
      :item-types="itemTypes"
      @saved="onItemSaved"
    />
    <BatchFurnDialog ref="batchFurnDialogRef" :houses="houses" :furnitures="furnitures" :rooms="rooms" @applied="onBatchApplied" />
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
      :labels="roomTargetLabels"
      @saved="onRoomSaved"
      @resume="resumeDrawing"
    />
    <FurDialog ref="furDialogRef" :rooms="rooms" :houses="houses" :furniture-types="furnitureTypes" @saved="onFurSaved" />
    <HouseDialog ref="houseDialogRef" />
    <HouseShareDialog ref="shareDialogRef" />
  </div>
</template>

<script setup>
import { validOutline } from '../roomDraft'
import { polysOverlap, polyArea, insideOrOn } from '../floorPlanCanvasUtil'
import { outlineOf, placed, centerOf, fitsRoom, updatedLayoutObjects } from '../planEdit'
import FurnitureInspector from '../FurnitureInspector.vue'
import { useFurnishing, furnPresets } from '../useFurnishing'
import { useRoomEditor } from '../useRoomEditor'
import { provideItemWrites, responseCode, describePlanImpact } from '../itemWrites'
import RoomInspector from '../RoomInspector.vue'
import PlanLayers from '../PlanLayers.vue'
import { usePlanPreferences } from '../usePlanPreferences'
import { roomDesign } from '../roomDesign'
const SpaceView = defineAsyncComponent(() => import('../SpaceView.vue'))
import JunctionDialog from '../dialogs/JunctionDialog.vue'
const RoomDesignDialog = defineAsyncComponent(() => import('../dialogs/RoomDesignDialog.vue'))
import SegmentDialog from '../dialogs/SegmentDialog.vue'
import RoomSizeDialog from '../dialogs/RoomSizeDialog.vue'
import { followsPlanRevision, planPayload, usePlanHistory } from '../usePlanHistory'
import {
  placePath,
  filterMatches,
  locationFilters,
  levelOf,
  levelCaption,
  levelAction,
  canSeePlan,
  orderMatches,
  sameId,
  canEditItem,
  normalizedItem,
  isManual,
  updateSelection,
} from '../itemLocation'
import { defineAsyncComponent, ref, computed, onMounted, onBeforeUnmount, watch, nextTick, inject } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useAppBack } from '@/composables/useAppBack'
import { useItemSearchStore } from '@/stores/itemSearch'
import { useThemeStore } from '@/stores/theme'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowUp, ArrowDown, Back, Search, CopyDocument, Delete, Edit, Microphone } from '@element-plus/icons-vue'
import PlanImageDialog from '../dialogs/PlanImageDialog.vue'
import { itemApi, aiApi } from '@/api'
import { useI18n } from 'vue-i18n'
import { furnitureIcon } from '@/utils/furnitureIcon'
import { splitPoly, mergePolys, pickDefaultFloor, isFloorNumber } from '@/utils/floorPlanGeom'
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
import HouseShareDialog from '../dialogs/HouseShareDialog.vue'

const props = defineProps({
  tab: { type: String, default: 'houses' },
  keyword: { type: String, default: '' },
  roomFilter: { type: [Number, String], default: null },
  roomHouseFilter: { type: [Number, String], default: null },
})
const listMode = defineModel('listMode', { default: false })
const listOrigin = ref(false)
function toggleList() {
  if (!listMode.value) clearSearch()
  listOrigin.value = false
  listMode.value = !listMode.value
}

const { t, locale } = useI18n()
const userStore = useUserStore()
const itemTypes = ['KITCHENWARE', 'INGREDIENT', 'DAILY', 'CLOTHES', 'TOOL', 'OTHER']
const furnitureTypes = furnPresets.map((p) => p.type)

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
const sceneOpen = ref(route.query.view === '3d')
const sceneRef = ref(null)
const catalogReady = ref(false)
const deviceRequest = ref(sceneOpen.value && typeof route.query.device === 'string' ? route.query.device : null)
// 深链只消费一次。按已授权的房屋与房间 ID 找到当前楼层，不能从地址指定无权读取的落点。
function openDeviceRoom(choice) {
  if (!choice || !sameId(deviceRequest.value, choice.id) || !inScene.value) return false
  const house = houses.value.find((h) => !h.shared && sameId(h.id, choice.houseId))
  const room = house && rooms.value.find((r) => sameId(r.id, choice.roomId) && sameId(r.houseId, house.id))
  if (room && isFloorNumber(room.floor) && (!sameId(currentHouseId.value, house.id) || currentFloor.value !== Number(room.floor))) {
    floorTouched.value = true
    currentHouseId.value = house.id
    currentFloor.value = Number(room.floor)
    void loadFloorPlan()
    return false
  }
  deviceRequest.value = null
  return true
}
async function clearSceneLink() {
  deviceRequest.value = null
  if (route.query.view !== '3d') return
  const query = { ...route.query }
  delete query.view
  delete query.device
  await router.replace({ path: route.path, query, hash: route.hash })
}
const inScene = computed(() => sceneOpen.value && mode.value === 'view' && !listMode.value && (!focusedSearch.value || mapOpen.value))
function openScene() {
  rememberView()
  sceneOpen.value = true
}
async function closeScene() {
  sceneOpen.value = false
  await clearSceneLink()
  await restoreView()
  if (activeId.value != null) canvasRef.value?.focusItem(activeId.value)
}
function sceneSearch(value) {
  if (typeof value === 'string') searchKeyword.value = value
  void runSearch()
}
const searchInput = ref(null)
const compactBar = window.matchMedia('(max-width: 430px)')
const narrowSearch = ref(compactBar.matches)
function syncSearchWidth() {
  narrowSearch.value = compactBar.matches
}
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
const pickedRows = ref(new Map())
const selectedIds = computed(() => [...pickedRows.value.keys()])
// 房间批量编辑
const roomSelectMode = ref(false)
const selectedRoomIds = ref([])
watch([mode, planKey, sidebarTab], () => {
  roomSelectMode.value = false
  selectedRoomIds.value = []
})

const itemDialogRef = ref(null)
const batchFurnDialogRef = ref(null)
const roomDialogRef = ref(null)
const furDialogRef = ref(null)
const furnItemsDialogRef = ref(null)
const houseDialogRef = ref(null)
const shareDialogRef = ref(null)

const locationKey = ref('all'),
  searchArea = ref('all')
const activeId = ref(null),
  pendingFocus = ref(null),
  resultPane = ref(null),
  resultCompact = ref(false)
const brokenImages = ref(new Set()),
  viewing = ref(null),
  missingMarker = ref(false)
const locating = computed(() => pendingFocus.value != null)
const locationText = (it) => placePath(it) || t('windowTools.noLocation')
const filteredResults = computed(() => filterMatches(searchResults.value, searchArea.value, currentHouseId.value))
const locations = computed(() => locationFilters(filteredResults.value, t('windowTools.noLocation')))
const visibleResults = computed(() => locations.value.find((g) => g.key === locationKey.value)?.items ?? filteredResults.value)
const canLocate = (it) => canSeePlan(it) && levelOf(it) !== 'text' && houses.value.some((h) => sameId(h.id, it.house_id))
const mapped = computed(() => visibleResults.value.filter(canLocate))
const activeItem = computed(() => mapped.value.find((it) => sameId(it.id, activeId.value)))
const cabinetSpot = ref(null)
const highlightItemIds = computed(() => (cabinetSpot.value != null ? [cabinetSpot.value] : activeItem.value ? [activeItem.value.id] : []))
watch(
  [planKey, mode, floorPlan, searchResults, selectedFurnitureId],
  () => {
    cabinetSpot.value = null
  },
  { flush: 'sync' },
)
const resultAction = (it) => t('windowTools.' + (canLocate(it) ? levelAction(it) : 'readNote'))
const openResult = (it) => {
  if (canLocate(it)) return focusedSearch.value ? showMap(it) : locateItem(it)
  viewing.value = it
}
function editRecord() {
  const item = viewing.value
  viewing.value = null
  openItem(item)
}
function stepHit(delta) {
  if (!mapped.value.length) return
  const i = mapped.value.indexOf(activeItem.value)
  return showMap(mapped.value[(i + delta + mapped.value.length) % mapped.value.length])
}
function saveOffset() {
  if (focusedSearch.value && resultPane.value && !searchBusy.value && !mapOpen.value) searchMemory.offset = resultPane.value.scrollTop
}
function restoreOffset() {
  const pane = resultPane.value
  if (pane && !mapOpen.value) pane.scrollTop = searchMemory.offset || 0
}
function filterArea(value) {
  searchArea.value = value
  searchMemory.area = value
  filterGroup('all')
}
function filterGroup(value) {
  locationKey.value = value
  searchMemory.group = value
  searchMemory.selection = null
  searchMemory.offset = 0
  clearFocus()
  if (mapOpen.value && visibleResults.value.length === 1 && mapped.value.length) locateItem(mapped.value[0])
}
let focusSeq = 0
function clearFocus() {
  ++focusSeq
  activeId.value = null
  pendingFocus.value = null
  selectedFurnitureId.value = null
  viewing.value = null
  missingMarker.value = false
}
watch(
  planKey,
  () => {
    activeId.value = null
    selectedFurnitureId.value = null
  },
  { flush: 'sync' },
)

const libraryFurnitures = computed(() => furnitures.value.filter((f) => !f.roomId))
// 家具当前所在房间名 / 存放物品数(侧栏家具列表展示)
const furnRoomName = (f) => floorPlan.value.rooms.find((r) => sameId(r.id, f.roomId))?.name || ''
const furnItemCount = (f) => floorPlan.value.items.filter((it) => sameId(it.furnitureId, f.id)).length
const unplacedRooms = computed(() => floorPlan.value.rooms.filter((r) => !r.geometry || r.geometry.trim() === '[]'))
const roomTargetLabels = computed(() => {
  const plans = floorPlan.value
  const counters = new Map(unplacedRooms.value.map((r) => [String(r.id), { furniture: 0, items: 0 }]))
  const cabinets = new Map()
  for (const f of plans.furnitures) {
    const stats = counters.get(String(f.roomId))
    if (stats) {
      stats.furniture++
      cabinets.set(String(f.id), stats)
    }
  }
  for (const item of plans.items) {
    const stats = item.furnitureId != null ? cabinets.get(String(item.furnitureId)) : counters.get(String(item.roomId))
    if (stats) stats.items++
  }
  return new Map(
    unplacedRooms.value.map((r) => [r.id, t('planStudio.roomTarget', { ...counters.get(String(r.id)), floor: r.floor, id: String(r.id) })]),
  )
})
const currentHouse = computed(() => houses.value.find((h) => sameId(h.id, currentHouseId.value)))
// 解析某房子的 floorPlans JSON(缺失或脏数据一律返回空对象)
const floorPlansOf = (house) => {
  if (house && house.floorPlans) {
    try {
      const levels = JSON.parse(house.floorPlans)
      return levels && typeof levels === 'object' && !Array.isArray(levels) ? levels : {}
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
    if (sameId(room.houseId, currentHouseId.value) && isFloorNumber(room.floor)) set.add(Number(room.floor))
  }
  if (planReady.value) for (const r of floorPlan.value.rooms) if (isFloorNumber(r.floor)) set.add(Number(r.floor))
  const house = currentHouse.value
  if (house && house.floorPlans) {
    try {
      const fp = floorPlansOf(house)
      Object.keys(fp).forEach((k) => {
        if (isFloorNumber(k)) set.add(Number(k))
      })
      // 按 floorOrder 排序(若配置了)
      const order = Array.isArray(fp.floorOrder) ? fp.floorOrder.filter(isFloorNumber).map(Number) : []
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
const imageVisible = computed(() => floorPlansOf(currentHouse.value)[currentFloor.value]?.imageVisible !== false)
async function patchLevel(patch, floor = currentFloor.value, houseId = currentHouseId.value) {
  try {
    await writes.write('levels', { houseId, action: 'PATCH', floor, patch }, houseId, { houseId })
    return true
  } catch {
    if (!notice.value) await writes.reload()
    return false
  }
}
const saveOpacity = (val) => patchLevel({ opacity: val })
const onSaveImageTransform = (img) => patchLevel({ img })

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
    const first = (deviceRequest.value && houses.value.find((h) => !h.shared)) || houses.value[0]
    currentHouseId.value = first?.id ?? null
    currentFloor.value = defaultFloorOf(first)
    loadFloorPlan()
  }
  loadRooms()
}
// 默认楼层:有 1 楼选 1 楼;没有 1 楼(纯地下/跳层编号)选最高层。
// 楼层来源 = floorPlans JSON 键 ∪ 房间 floor(房间可能未进楼层配置)。
const defaultFloorOf = (house) =>
  pickDefaultFloor(
    house?.floorPlans,
    rooms.value.filter((r) => sameId(r.houseId, house?.id)).map((r) => r.floor),
  )
let roomsSeq = 0,
  furnSeq = 0,
  itemsSeq = 0
const loadRooms = async () => {
  const account = identity.value,
    seq = ++roomsSeq
  const rows = await itemApi.rooms()
  if (!alive || account !== identity.value || seq !== roomsSeq) return
  rooms.value = rows
  catalogReady.value = true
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
  const account = identity.value,
    seq = ++furnSeq
  const rows = await itemApi.furnitures()
  if (!alive || account !== identity.value || seq !== furnSeq) return
  furnitures.value = rows
}
const loadItems = async () => {
  const account = identity.value,
    seq = ++itemsSeq
  const rows = await itemApi.list({ keyword: props.keyword || undefined })
  if (alive && account === identity.value && seq === itemsSeq) items.value = rows
}

let floorPlanSeq = 0
function alignCatalog(data) {
  // Keep the room/library selectors up to date without reloading every item after each wall drag.
  const latestRooms = new Map(data.rooms.map((r) => [String(r.id), r]))
  const latestFurniture = new Map(data.furnitures.map((f) => [String(f.id), f]))
  rooms.value = rooms.value.map((r) => (latestRooms.has(String(r.id)) ? { ...r, ...latestRooms.get(String(r.id)) } : r))
  furnitures.value = furnitures.value.map((f) => (latestFurniture.has(String(f.id)) ? { ...f, ...latestFurniture.get(String(f.id)) } : f))
}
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
    if (
      (data.houseId != null && !sameId(currentHouseId.value, data.houseId)) ||
      (data.floor != null && Number(data.floor) !== currentFloor.value)
    ) {
      failedPlan.value = key
      return false
    }
    if (
      currentHouse.value &&
      currentHouse.value.planVersion != null &&
      data.planVersion > currentHouse.value.planVersion &&
      !writes.busy.value
    )
      history.clear()
    floorPlan.value = data
    alignCatalog(data)
    if (currentHouse.value && data.planVersion != null) currentHouse.value.planVersion = data.planVersion
    loadedPlan.value = key
    return true
  } catch (e) {
    if (alive && seq === floorPlanSeq && key === planKey.value && clearIfDenied(e)) return false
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
const updateFloorRulers = (houseId, floor, rulers) => patchLevel({ rulers: rulers?.length ? rulers : null }, floor, houseId)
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
  clearFocus()
  ++switchSeq
  floorTransition.value = { direction: 'down', phase: '' }
  floorTouched.value = true
  currentFloor.value = defaultFloorOf(currentHouse.value)
  await loadFloorPlan()
}
const importRef = ref(null)
const sheetInput = ref(null)
async function startSheet(kind, event) {
  const file = event?.target?.files?.[0]
  if (event?.target) event.target.value = ''
  if ((kind === 'file' && !file) || !planReady.value || !supported.value || savingEdit.value || mode.value === 'edit') return
  const key = planKey.value
  await toggleEdit()
  await nextTick()
  if (!alive || key !== planKey.value || mode.value !== 'edit') return
  if (kind === 'size') sizeOpen.value = true
  else if (kind === 'file') uploadFloorPlan(file)
  else if (kind === 'existing') {
    openPalette('rooms')
    await nextTick()
    document.querySelector('.fp-sidebar .fp-existing')?.focus()
  } else await selectTool('draw-rect')
}
function uploadFloorPlan(file) {
  importRef.value?.open(file)
  return false
}
async function setBackground(url, done) {
  const ok = await patchLevel({ imageUrl: url, img: { x: 0, y: 0, k: 1 }, opacity: 1, imageVisible: true })
  if (ok) {
    fitKey.value++
    drawer.value = false
  }
  done(ok)
}
// 用户确认期间，账户、楼层或图纸版本可能已被其他操作切换。
function levelGuard() {
  const session = contextEpoch.value,
    key = planKey.value,
    version = currentHouse.value?.planVersion
  return () =>
    alive &&
    session === contextEpoch.value &&
    key === planKey.value &&
    planReady.value &&
    currentHouse.value?.planVersion === version &&
    mode.value === 'edit'
}
async function removeImage() {
  const current = levelGuard()
  if (!(await confirmAction(t('windowTools.removeBgConfirm', { floor: currentFloor.value }))) || !current()) return
  if (await patchLevel({ imageUrl: null, img: null, opacity: null, imageVisible: null })) {
    tool.value = 'select'
    fitKey.value++
  }
}
async function onCalibrate(pxDist) {
  if (!Number.isFinite(pxDist) || pxDist <= 0) return ElMessage.warning(t('windowTools.scaleInvalid'))
  const current = levelGuard()
  const old = scale.value
  const { value } = await ElMessageBox.prompt(t('item.calibratePrompt'), t('item.calibrate'), {
    inputValue: '1.0',
    closeOnClickModal: false,
    inputValidator: (v) => (Number.isFinite(Number(v)) && Number(v) > 0 && pxDist / Number(v) <= 1e6) || t('windowTools.scaleInvalid'),
  }).catch(() => ({}))
  if (!value || !current()) return
  const next = Number((pxDist / Number(value)).toFixed(6))
  if (!(next > 0)) return ElMessage.warning(t('windowTools.scaleInvalid'))
  const drawn = floorPlan.value.rooms.filter((r) => outlineOf(r).length >= 3)
  const area = drawn.reduce((sum, r) => sum + polyArea(outlineOf(r)), 0)
  if (
    !(await confirmAction(
      t('windowTools.scaleDiff', {
        from: Number(old.toFixed(3)),
        to: Number(next.toFixed(3)),
        n: drawn.length,
        old: (area / old ** 2).toFixed(2),
        next: (area / next ** 2).toFixed(2),
      }),
    ))
  )
    return
  if (current() && (await patchLevel({ scale: next }))) {
    tool.value = 'select'
    history.clear()
  }
}
const onCalibrateConfirm = onCalibrate
const copyName = ref('')
const draftNote = ref('')
const drawTarget = ref(null)
function onDuplicateRoom(id) {
  const r = floorPlan.value.rooms.find((x) => x.id === id),
    poly = r && outlineOf(r)
  if (!validOutline(poly)) return
  const x = Math.min(...poly.map((p) => p.x)),
    y = Math.min(...poly.map((p) => p.y))
  copyName.value = (r.name + t('item.duplicateSuffix')).slice(0, 50)
  drawTarget.value = null
  chooseTemplate(poly.map((p) => ({ x: (p.x - x) / scale.value, y: (p.y - y) / scale.value })))
}
function drawExisting(r) {
  drawer.value = false
  drawTarget.value = r.id
  copyName.value = ''
  draftNote.value = ''
  tool.value = 'draw-rect'
}
function selectSideRoom(r) {
  if (roomSelectMode.value) {
    selectedRoomIds.value = updateSelection(selectedRoomIds.value, r.id, !selectedRoomIds.value.includes(r.id))
    return
  }
  if (!validOutline(outlineOf(r))) return drawExisting(r)
  tool.value = 'select'
  pick({ kind: 'room', id: r.id })
  nextTick(() => canvasRef.value?.focusRoom(r.id))
}
const viewByFloor = new Map()
function rememberView() {
  const v = canvasRef.value?.snapshotView()
  if (v && planReady.value) {
    if (viewByFloor.size >= 50) viewByFloor.delete(viewByFloor.keys().next().value)
    viewByFloor.set(planKey.value, v)
  }
}
async function restoreView() {
  const key = planKey.value
  await nextTick()
  if (alive && key === planKey.value && viewByFloor.has(key)) canvasRef.value?.restoreView(viewByFloor.get(key))
}
const switchFloor = async (f, keepPlacement = false) => {
  if (!keepPlacement && pendingFurniture.value && !(await confirmDiscard())) return
  const retained = keepPlacement ? pendingFurniture.value : null
  floorTouched.value = true
  const seq = ++switchSeq
  const from = planKey.value,
    oldFloor = currentFloor.value
  rememberView()
  if (f === currentFloor.value) {
    floorTransition.value = { direction: 'down', phase: '' }
    return
  }
  clearFocus()
  const direction = f > currentFloor.value ? 'up' : 'down'
  // Phase 1: exit animation (old content visible, 400ms)
  floorTransition.value = { direction, phase: 'exit' }
  if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches && mode.value !== 'edit') await new Promise((r) => setTimeout(r, 200))
  if (!alive || seq !== switchSeq) return
  if (from !== planKey.value) {
    floorTransition.value = { direction, phase: '' }
    return
  }
  currentFloor.value = f
  const loaded = await loadFloorPlan()
  if (!loaded && alive && seq === switchSeq && currentHouseId.value) {
    currentFloor.value = oldFloor
    await loadFloorPlan()
    ElMessage.warning(t('windowTools.skipFloor'))
  }
  if (retained && alive && seq === switchSeq) {
    pendingFurniture.value = retained
    tool.value = 'place'
  }
  if (alive && seq === switchSeq) await restoreView()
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
const newFloor = ref(2)
watch(manageLevels, (open) => {
  if (open) newFloor.value = Math.max(...floors.value) + 1
})
function confirmAction(message) {
  return ElMessageBox.confirm(message, t('windowTools.reviewChanges'), {
    type: 'warning',
    closeOnClickModal: false,
    customClass: 'item-change-review',
  }).then(
    () => true,
    () => false,
  )
}
const describeImpact = (info) => describePlanImpact(info, t)
async function levelChange(data, message = '', nextFloor = null, houseId = currentHouseId.value) {
  const intent = { houseId, floor: currentFloor.value, ...data }
  if (message) {
    const info = await writes.preview(intent)
    if (!(await confirmAction(message + '\n' + describeImpact(info)))) return false
    intent.previewId = info.previewId
  }
  await writes.write('levels', intent, houseId, {
    houseId,
    after: () => {
      history.clear()
      if (nextFloor != null && currentHouseId.value === houseId) {
        currentFloor.value = nextFloor
        floorTouched.value = true
        fitKey.value++
      }
    },
  })
  return true
}
const addFloor = async () => {
  const to = newFloor.value
  if (!Number.isInteger(to)) return ElMessage.warning(t('windowTools.floorRequired'))
  if (floors.value.includes(to)) return ElMessage.warning(t('item.floorRenameExists'))
  if (await levelChange({ action: 'ADD', targetFloor: to }, '', to)) manageLevels.value = false
}
async function swapFloor(a, b) {
  const order = [...floors.value],
    i = order.indexOf(a),
    j = order.indexOf(b)
  if (i < 0 || j < 0) return
  ;[order[i], order[j]] = [order[j], order[i]]
  await levelChange({ action: 'ORDER', floorOrder: order })
}
const confirmDiscard = async () => {
  if (!editingPoints.value && !canvasRef.value?.rectFirst && !pendingFurniture.value && !preset.value) return true
  try {
    await ElMessageBox.confirm(
      t(pendingFurniture.value ? 'windowTools.draftFurn' : 'windowTools.discardOutline'),
      t('item.editFloorPlan'),
      {
        confirmButtonText: t('windowTools.discardDrawing'),
        cancelButtonText: t('windowTools.keepDrawing'),
        type: 'warning',
      },
    )
    return true
  } catch {
    return false
  }
}
const toggleEdit = async () => {
  if (
    !userStore.isLoggedIn ||
    savingEdit.value ||
    (mode.value !== 'edit' && (!planReady.value || !supported.value)) ||
    !(await confirmDiscard())
  )
    return
  if (mode.value !== 'edit') {
    clearSearch()
    if (sceneOpen.value) await closeScene()
  }
  pendingFurniture.value = null
  drawTarget.value = null
  copyName.value = ''
  draftNote.value = ''
  canvasRef.value?.cancelPending()
  const leaving = mode.value === 'edit'
  mode.value = leaving ? 'view' : 'edit'
  tool.value = 'select'
  if (leaving) {
    pick(null)
    loadItems()
  }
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
  const ok = await levelChange(
    { action: 'RENUMBER', floor: oldF, targetFloor: nf },
    t('windowTools.renameConfirm', { from: oldF, to: nf }),
    oldF === currentFloor.value ? nf : null,
  )
  if (ok) renamingFloor.value = null
}
async function deleteFloor(floor) {
  const rest = floors.value.filter((f) => f !== floor)
  if (!rest.length) return
  const to = currentFloor.value === floor ? (rest.includes(1) ? 1 : Math.max(...rest)) : null
  if (await levelChange({ action: 'DELETE_FLOOR', floor }, t('item.floorDeleteConfirm', { floor }) + ' ' + t('windowTools.noUndo'), to))
    manageLevels.value = false
}
async function moveRooms(to) {
  if (!selectedRoomIds.value.length) return
  if (
    await levelChange(
      { action: 'MOVE_ROOMS', roomIds: [...selectedRoomIds.value], targetFloor: to },
      t('windowTools.moveFloorHint', { floor: to }) + ' ' + t('windowTools.noUndo'),
      to,
    )
  ) {
    selectedRoomIds.value = []
    roomSelectMode.value = false
  }
}
const sizeOpen = ref(false)
const segmentOpen = ref(false)
const savedEdit = ref(false)
const structureBusy = ref(false)
const identity = computed(() =>
  [userStore.isLoggedIn, userStore.userInfo?.id, userStore.userInfo?.familyId, userStore.userInfo?.role].join('/'),
)
const layers = usePlanPreferences(identity)
const finishRoom = ref(null)
function designRoom() {
  if (chosenRoom.value)
    finishRoom.value = {
      room: chosenRoom.value,
      edge: selection.value?.kind === 'edge' ? selection.value.index : 0,
      version: floorPlan.value.planVersion,
    }
}
async function saveDesign(design) {
  const draft = finishRoom.value
  if (!draft || savingEdit.value) return
  if (draft.version !== floorPlan.value.planVersion) {
    finishRoom.value = null
    ElMessage.warning(t('windowTools.conflictPlan'))
    return
  }
  const id = draft.room.id
  const prior = roomDesign(draft.room)
  const after = JSON.stringify(design)
  const ok = prior.review
    ? await saveStructure(() => writes.write('updateRoom', { design: after }, id))
    : await history.record([{ type: 'design', id, before: JSON.stringify(prior), after }])
  if (ok) {
    if (prior.review) history.clear()
    finishRoom.value = null
  }
}
const writes = provideItemWrites({
  houses,
  currentHouseId,
  floorPlan,
  planReady,
  savedEdit,
  refresh: refreshAll,
  reset: resetContext,
  identity,
})
const { unknown, retry, notice, reloading, supported } = writes
function resumeWrite() {
  const again = retry.value
  retry.value = null
  again?.(true)
}
const contextEpoch = ref(0),
  checkingAccess = ref(false)
async function checkOnResume(event) {
  if (
    document.hidden ||
    (event?.type === 'pageshow' && !event.persisted) ||
    !userStore.isLoggedIn ||
    !alive ||
    !houses.value.length ||
    writes.busy.value ||
    checkingAccess.value ||
    notice.value === 'confirmedOffline'
  )
    return
  const session = contextEpoch.value,
    key = planKey.value
  checkingAccess.value = true
  try {
    const fresh = await itemApi.houses()
    if (!alive || session !== contextEpoch.value || writes.busy.value || key !== planKey.value) return
    const byId = new Map(fresh.map((h) => [String(h.id), h.planVersion]))
    if (houses.value.some((h) => !byId.has(String(h.id)))) {
      clearIfDenied({ code: 404 })
      return
    }
    const changed = houses.value.some((h) => h.planVersion != null && h.planVersion !== byId.get(String(h.id)))
    if (changed) {
      if (mode.value === 'edit' || unsavedItem()) {
        history.clear()
        notice.value = 'conflictPlan'
      } else {
        viewing.value = null
        await writes.reload()
      }
    } else if (notice.value === 'reloadLocked') notice.value = ''
  } catch (e) {
    if (alive && contextEpoch.value === session && !clearIfDenied(e)) notice.value = 'reloadLocked'
  } finally {
    if (session === contextEpoch.value) checkingAccess.value = false
  }
}
function resetContext() {
  sceneOpen.value = false
  deviceRequest.value = null
  catalogReady.value = false
  finishRoom.value = null
  listOrigin.value = false
  contextEpoch.value++
  checkingAccess.value = false
  aiDlg.value = false
  aiText.value = ''
  cancelVoice()
  viewByFloor.clear()
  beforeSearch = null
  ++switchSeq
  ++housesSeq
  ++searchSeq
  ++floorPlanSeq
  ++roomsSeq
  ++furnSeq
  ++itemsSeq
  history.clear()
  clearSearch()
  searchMemory.$reset?.()
  pickedRows.value.clear()
  selectMode.value = false
  selectedRoomIds.value = []
  reshapeDraft.value = null
  mode.value = 'view'
  tool.value = 'select'
  manageLevels.value = false
  pendingFurniture.value = null
  preset.value = null
  pick(null)
  houses.value = []
  rooms.value = []
  furnitures.value = []
  items.value = []
  currentHouseId.value = null
  currentFloor.value = 1
  floorTouched.value = false
  loadedPlan.value = null
  floorPlan.value = { rooms: [], items: [], furnitures: [], scale: 100 }
}
watch(identity, () => {
  writes.invalidate()
  resetContext()
  if (userStore.isLoggedIn) loadHouses()
})
const revisions = ref([])
const revisionIndex = ref(0)
const revisionFocus = computed(() => revisions.value[revisionIndex.value])
function showRevision() {
  const item = revisionFocus.value
  if (item?.kind === 'room') canvasRef.value?.focusRoom(item.id)
  else if (item) canvasRef.value?.focusFurniture(item.id)
}
function nextRevision() {
  if (!revisions.value.length) return
  revisionIndex.value = (revisionIndex.value + 1) % revisions.value.length
  showRevision()
}
watch(
  [planKey, mode, tool, floorPlan, contextEpoch],
  () => {
    revisions.value = []
    revisionIndex.value = 0
  },
  { flush: 'sync' },
)
async function refreshAll(method, confirmed = false) {
  const prior = !confirmed && notice.value === 'conflictPlan' && mode.value === 'edit' ? floorPlan.value : null
  if (!confirmed) {
    history.clear()
    savedEdit.value = false
    pick(null)
    reshapeDraft.value = null
  }
  if (method === 'saveFloorGeometry') return loadFloorPlan()
  const account = identity.value,
    seq = ++housesSeq
  const id = currentHouseId.value,
    level = currentFloor.value,
    key = planKey.value
  const req = ++floorPlanSeq
  ++roomsSeq
  ++itemsSeq
  ++furnSeq
  const [hs, rs, fs, rows, data] = await Promise.all([
    itemApi.houses(),
    itemApi.rooms(),
    itemApi.furnitures(),
    itemApi.list({ keyword: props.keyword || undefined }),
    id != null ? itemApi.floorPlan(id, level) : null,
  ])
  if (!alive || seq !== housesSeq || req !== floorPlanSeq || account !== identity.value || key !== planKey.value) return false
  houses.value = hs
  rooms.value = rs
  furnitures.value = fs
  items.value = rows
  if (!data && hs.length) {
    currentHouseId.value = hs[0].id
    currentFloor.value = defaultFloorOf(hs[0])
    return loadFloorPlan()
  }
  if (data) {
    if ((data.houseId != null && !sameId(data.houseId, id)) || (data.floor != null && Number(data.floor) !== level)) return false
    floorPlan.value = data
    alignCatalog(data)
    if (currentHouse.value && data.planVersion != null) currentHouse.value.planVersion = data.planVersion
    loadedPlan.value = key
    failedPlan.value = null
    if (prior) revisions.value = updatedLayoutObjects(prior, data)
  }
  if (searchResults.value.length && searched.value) await runSearch(true)
  return true
}
function clearIfDenied(e) {
  if ([401, 403, 404].includes(responseCode(e))) {
    writes.invalidate()
    resetContext()
    notice.value = 'revokedPlan'
    return true
  }
  return false
}
const preset = ref(null)
async function selectTool(id) {
  drawer.value = false
  if (tool.value === id && !preset.value) return
  if (!(await confirmDiscard())) return
  canvasRef.value?.cancelPending()
  if (!id.startsWith('draw-')) {
    drawTarget.value = null
    copyName.value = ''
    draftNote.value = ''
  }
  pendingFurniture.value = null
  preset.value = null
  tool.value = id
  if (id === 'select') pick(null)
}
function chooseTemplate(shape) {
  preset.value = shape
  tool.value = 'draw-rect'
}
watch(tool, () => {
  if (tool.value !== 'draw-rect') preset.value = null
  if (tool.value !== 'draw-poly') segmentOpen.value = false
})
const snapDrawing = ref(true)
const drawingRoom = computed(() => ['draw-poly', 'draw-rect'].includes(tool.value))
const floorStats = computed(() => {
  const paths = floorPlan.value.rooms.map(outlineOf).filter((path) => path.length >= 3)
  return { count: paths.length, area: (paths.reduce((sum, path) => sum + polyArea(path), 0) / scale.value ** 2).toFixed(2) }
})
const drawTools = [
  { id: 'select', key: 'V', label: 'selectTool', icon: 'M4 3 20 12 13 14 10 21Z' },
  { id: 'draw-rect', key: 'R', label: 'rectTool', icon: 'M3 5H21V19H3Z' },
  { id: 'draw-poly', key: 'P', label: 'polyTool', icon: 'M3 5H13V10H21V20H3Z' },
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
    if (group.length === 1 && group[0].type === 'item') {
      const change = group[0],
        source = floorPlan.value.items.find((i) => sameId(i.id, change.id))
      return writes.write('locations', { items: [{ id: change.id, expectedLocationVersion: source?.locationVersion, ...change[side] }] })
    }
    if (group.length === 1 && group[0].type === 'design') {
      const change = group[0]
      return writes.write('updateRoom', { design: change[side] }, change.id)
    }
    const payload = planPayload(group, side, key)
    if (side === 'before') payload.pins = group.flatMap((change) => change.pins || [])
    return writes.write('saveFloorGeometry', payload)
  },
  async (failed) => {
    if (!notice.value && !writes.busy.value && (failed || !planReady.value)) await reconcilePlan()
  },
  () => (!notice.value && planReady.value ? floorPlan.value.planVersion : null),
)
const {
  selection,
  isolated,
  preview: roomPreview,
  junction,
  chooseWalls,
  dimensions,
  drawer,
  locked,
  reviewing,
  scale,
  room: chosenRoom,
  furniture: chosenFurniture,
  inspector,
  pick,
  toggleLock,
  transform,
  moveRoom,
} = useRoomEditor({ floorPlan, planKey, history, canvasRef, mode, tool })
// 快速回读或减少动效时，确认框可能在第二次点按前消失。防止点击落到底层的微调、删除或画布。
const reviewClosing = ref(false)
let reviewRelease
watch(
  reviewing,
  (open, wasOpen) => {
    clearTimeout(reviewRelease)
    reviewClosing.value = !open && wasOpen
    if (reviewClosing.value)
      reviewRelease = setTimeout(() => {
        reviewClosing.value = false
      }, 350)
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => clearTimeout(reviewRelease))
const reshapeDraft = ref(null)
const reshaping = ref(false)
const savingEdit = computed(
  () =>
    checkingAccess.value ||
    writes.busy.value ||
    !!notice.value ||
    history.busy.value ||
    levelBusy.value ||
    reshaping.value ||
    reviewing.value ||
    structureBusy.value,
)
const {
  pendingFurniture,
  placement,
  furnitureQuery,
  furnitureSections,
  selectFurn,
  beginPlace,
  finishPlace,
  nudgeFurniture,
  placePoint,
  confirmPlace,
  moveToFloor,
  onSaveFurnitureGeometry,
  onPlaceFurnitureFromDrop,
  onCreateFurniture,
  presetName,
} = useFurnishing({
  floorPlan,
  currentFloor,
  scale,
  furnitures,
  libraryFurnitures,
  canvasRef,
  pick,
  chosenFurniture,
  locked,
  tool,
  drawer,
  history,
  switchFloor,
  busy: savingEdit,
  planReady,
  writePlacement: (id, box) => saveStructure(() => writes.write('placeFurniture', { ...box, action: 'PLACE' }, id)),
  saveNew: (data) => saveStructure(() => writes.write('addFurniture', data)),
  refresh: () => nextTick(),
})
async function saveStructure(write) {
  if (savingEdit.value) return false
  structureBusy.value = true
  try {
    await write()
    savedEdit.value = true
    return true
  } finally {
    structureBusy.value = false
  }
}
function openPalette(group) {
  if (pendingFurniture.value) return
  pick(null)
  sidebarTab.value = group
  drawer.value = window.matchMedia('(max-width:899px)').matches
}
function toggleTools() {
  const open = !drawer.value
  if (pendingFurniture.value) return
  if (open) pick(null)
  drawer.value = open
}
async function clearOutline(r) {
  if (await levelChange({ action: 'CLEAR', roomIds: [r.id] }, t('windowTools.clearRoomHint', { name: r.name }))) pick(null)
}
function recordHere(roomId, furnitureId = null) {
  itemDialogRef.value?.open({
    houseId: currentHouseId.value,
    roomId,
    furnitureId,
    name: '',
    aliases: '',
    position: '',
    image_url: '',
    type: 'OTHER',
    quantity: null,
    unit: '',
    note: '',
    visibility: 'FAMILY',
  })
}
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
    : !pendingFurniture.value && !history.busy.value && (redo ? history.canRedo.value : history.canUndo.value)
const stepEdit = (redo) => {
  if (savingEdit.value || !canStep(redo)) return
  if (editingPoints.value) canvasRef.value.stepDraft(redo)
  else {
    canvasRef.value?.cancelPending()
    history.step(redo)
  }
}
watch(planKey, () => {
  finishRoom.value = null
  reshapeDraft.value = null
  savedEdit.value = false
  pendingFurniture.value = null
  drawTarget.value = null
  copyName.value = ''
  draftNote.value = ''
  canvasRef.value?.cancelPending()
  tool.value = 'select'
  sizeOpen.value = false
})
watch(sidebarTab, () => {
  tool.value = 'select'
})
async function showCabinetSpot(it) {
  clearSearch()
  selectedFurnitureId.value = it.furnitureId
  cabinetSpot.value = it.id
  await nextTick()
  if (!inScene.value && !canvasRef.value?.focusItem(it.id)) ElMessage.info(t('windowTools.noMarker'))
}
const onSelectFurniture = (id) => {
  selectedFurnitureId.value = id
  onEditFurnitureItems(id)
}
// ---- 家具物品管理(编辑模式双击家具) ----
const onEditFurnitureItems = (fId) => furnItemsDialogRef.value?.open(fId)
async function resumeDrawing(points, existing, name, note) {
  draftNote.value = note ?? draftNote.value
  drawTarget.value = existing || null
  copyName.value = name || ''
  tool.value = 'draw-poly'
  await nextTick()
  canvasRef.value?.resumeOutline(points)
}
const onCreateRoom = async (geometry) => {
  const shape = JSON.parse(geometry)
  if (!validOutline(shape)) return
  const collisions = floorPlan.value.rooms.filter((r) => polysOverlap(outlineOf(r), shape))
  if (collisions.length) {
    const ok = await ElMessageBox.confirm(
      t('windowTools.overlapConfirm', { names: collisions.map((r) => r.name).join('、') }),
      t('windowTools.reviewChanges'),
      { type: 'warning' },
    ).then(
      () => true,
      () => false,
    )
    if (!ok) return resumeDrawing(shape, drawTarget.value, copyName.value, draftNote.value)
  }
  roomDialogRef.value?.open({
    houseId: currentHouseId.value,
    name: copyName.value,
    _existingId: drawTarget.value,
    floor: currentFloor.value,
    note: draftNote.value,
    _geometry: geometry,
    _drawing: true,
    _tool: tool.value === 'draw-poly' ? 'draw-poly' : 'draw-rect',
  })
  drawTarget.value = null
  copyName.value = ''
  draftNote.value = ''
  tool.value = 'select'
}
// 从画布拖放摆放库内家具:指定房间+精确坐标(未设计楼层拦截,避免摆到看不见的默认坐标)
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
    await writes.write('updateRoom', { name: value, floor: room.floor, note: room.note }, id)
    ElMessage.success(t('common.success'))
    loadRooms()
    loadFloorPlan()
  } catch (e) {}
}
const doRenameFurniture = async (id, name) => {
  const f = floorPlan.value.furnitures.find((x) => x.id === id) || furnitures.value.find((x) => x.id === id)
  if (!f || !name || name === f.name) return
  await writes.write('updateFurniture', { name }, id)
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
const canRestoreShape = ref(false)
const undoShapeLabel = computed(() => (floorPlan.value.undo?.action === 'SPLIT' ? 'windowTools.undoSplit' : 'windowTools.undoMerge'))
let restoreExpiry
watch(
  () => floorPlan.value.undo,
  (op) => {
    clearTimeout(restoreExpiry)
    canRestoreShape.value = !!op?.requestId && op.undoSeconds > 0
    if (canRestoreShape.value)
      restoreExpiry = setTimeout(() => {
        canRestoreShape.value = false
      }, op.undoSeconds * 1000)
  },
)
onBeforeUnmount(() => clearTimeout(restoreExpiry))
async function undoReshape() {
  const undo = floorPlan.value.undo
  if (!undo || !canRestoreShape.value || !(await confirmAction(t('windowTools.undoStructure')))) return
  try {
    await writes.write('undoReshape', {}, undo.requestId)
    history.clear()
    pick(null)
  } catch {
    canRestoreShape.value = false
  }
}
async function previewReshape(sources, targets) {
  if (savingEdit.value || reshapeDraft.value) return
  if (targets.some(({ poly }) => !validOutline(poly))) {
    ElMessage.warning(t('windowTools.invalidWall'))
    return
  }
  const houseId = currentHouseId.value,
    floor = currentFloor.value,
    key = planKey.value
  const roomIds = sources.map((s) => s.id)
  const info = await writes.preview({ houseId, floor, action: 'RESHAPE', roomIds })
  if (key !== planKey.value || !alive) return
  const furniture = floorPlan.value.furnitures
    .filter((f) => roomIds.includes(f.roomId))
    .map((f) => {
      const point = placed(f) ? centerOf(f) : null
      const index = point ? targets.findIndex((t) => insideOrOn(point, t.poly)) : -1
      return { id: f.id, name: f.name, assigned: Math.max(index, 0), outside: !!point && (index < 0 || !fitsRoom(f, targets[index].poly)) }
    })
  reshapeDraft.value = {
    houseId,
    floor,
    sources: sources.map(({ id, geometry, name, note }) => ({ id, geometry, name, note })),
    targets,
    previewId: info.previewId,
    summary: describeImpact(info),
    furniture,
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

async function saveReshape({ targets, assignments, retain }) {
  if (!reshapeDraft.value || savingEdit.value) return
  const { houseId, floor, sources, previewId } = reshapeDraft.value
  reshaping.value = true
  const ordered = retain === sources[0].id ? sources : [...sources].reverse()
  try {
    await writes.write('reshapeRooms', {
      houseId,
      floor,
      sources: ordered.map(({ id, geometry }) => ({ id, geometry })),
      targets,
      previewId,
      assignments,
    })
    history.clear()
    reshapeDraft.value = null
    tool.value = 'select'
    pick({ kind: 'room', id: retain })
    await nextTick()
    canvasRef.value?.focusRoom(retain)
  } catch (e) {
    if (responseCode(e) === 409) {
      reshapeDraft.value = null
      history.clear()
      tool.value = 'select'
    }
  } finally {
    reshaping.value = false
  }
}

// 普通搜索与语义查询分开处理，地图读取不阻塞文字结果。
const searched = ref(false),
  semanticFailure = ref(false),
  submitted = ref('')
const searchSource = ref(''),
  aiSearching = ref(false)
let searchAbort
function stopSearch() {
  ++searchSeq
  searchAbort?.abort()
  searchAbort = null
  aiSearching.value = searchBusy.value = false
  searched.value = true
}
let beforeSearch = null
const onSearch = () => runSearch(false)
async function runSearch(restoring = false) {
  if (!userStore.isLoggedIn) return
  const query = searchKeyword.value.trim()
  if (!query) return clearSearch()
  if (!restoring && !beforeSearch && !focusedSearch.value && !searched.value && canvasRef.value)
    beforeSearch = { key: planKey.value, view: canvasRef.value.snapshotView() }
  const seq = ++searchSeq
  const selected = restoring ? (activeId.value ?? searchMemory.selection) : null
  searchAbort?.abort()
  const controller = new AbortController()
  searchAbort = controller
  if (focusedSearch.value) {
    searchMemory.submitted = query
    if (!restoring) {
      searchMemory.selection = null
      searchMemory.offset = 0
      searchMemory.area = searchMemory.group = 'all'
      searchMemory.house = currentHouseId.value
    }
  }
  clearFocus()
  const house = focusedSearch.value ? (searchMemory.house ?? currentHouseId.value) : currentHouseId.value
  locationKey.value = restoring ? searchMemory.group || 'all' : 'all'
  searchArea.value = restoring ? searchMemory.area || 'all' : 'all'
  submitted.value = query
  searchResults.value = []
  searched.value = false
  searchBusy.value = true
  searchFailure.value = aiSearching.value = semanticFailure.value = false
  try {
    let rows = await itemApi.list({ keyword: query }, controller.signal)
    if (seq !== searchSeq) return
    searchSource.value = 'keyword'
    if (!rows.length) {
      aiSearching.value = true
      const response = await itemApi.aiFind({ query }, controller.signal)
      if (seq !== searchSeq) return
      rows = response?.matches || []
      if (rows.length) searchSource.value = 'ai'
    }
    searchResults.value = orderMatches(rows, query, house)
    if (!locations.value.some((g) => g.key === locationKey.value)) locationKey.value = 'all'
    searched.value = true
    searchBusy.value = aiSearching.value = false
    const keep = visibleResults.value.find((row) => sameId(row.id, selected))
    if (keep && !mapOpen.value) activeId.value = keep.id
    if (restoring && focusedSearch.value) await nextTick(restoreOffset)
    if (seq !== searchSeq) return
    const first = keep && canLocate(keep) ? keep : visibleResults.value.length === 1 ? mapped.value[0] : null
    if (mapOpen.value || !focusedSearch.value) {
      if (first && (!selected || keep)) await locateItem(first, restoring)
      else if (restoring && selected && focusedSearch.value) await returnResults()
    }
  } catch (e) {
    if (seq !== searchSeq) return
    if (clearIfDenied(e)) return
    searchFailure.value = true
    semanticFailure.value = aiSearching.value
  } finally {
    if (seq === searchSeq) {
      searchAbort = null
      aiSearching.value = searchBusy.value = false
    }
  }
}
function clearSearch() {
  if (beforeSearch && beforeSearch.key === planKey.value && beforeSearch.view && !inScene.value)
    canvasRef.value?.restoreView(beforeSearch.view)
  beforeSearch = null
  stopSearch()
  clearFocus()
  if (focusedSearch.value) searchMemory.$reset()
  searchFailure.value = semanticFailure.value = searched.value = false
  searchKeyword.value = submitted.value = ''
  locationKey.value = searchArea.value = 'all'
  searchResults.value = []
  searchSource.value = ''
}
async function locateItem(it, rechecking = false) {
  if (!canLocate(it)) return false
  ++switchSeq
  floorTransition.value = { direction: 'down', phase: '' }
  const seq = ++focusSeq,
    search = searchSeq
  const house = houses.value.find((h) => sameId(h.id, it.house_id))
  const active = () => alive && seq === focusSeq && search === searchSeq
  floorTouched.value = true
  pendingFocus.value = it.id
  activeId.value = null
  missingMarker.value = false
  selectedFurnitureId.value = null
  currentHouseId.value = house.id
  currentFloor.value = Number(it.floor)
  try {
    if (!(await loadFloorPlan()) || !active()) {
      if (active() && focusedSearch.value) await returnResults()
      return false
    }
    await nextTick()
    if (!active()) return false
    const record = floorPlan.value.items.find((x) => sameId(x.id, it.id))
    if (!record) {
      // 已失效的选择必须从画布和列表一起清掉，避免在错误的楼层标注旧位置。
      searchResults.value = searchResults.value.filter((row) => !sameId(it.id, row.id))
      if (focusedSearch.value) {
        searchMemory.selection = null
        await returnResults()
      }
      ElMessage.info(t('windowTools.itemChanged'))
      if (!rechecking && active() && submitted.value && focusedSearch.value) void runSearch(true)
      return false
    }
    activeId.value = it.id
    selectedFurnitureId.value = record.furnitureId ?? null
    missingMarker.value = !inScene.value && !canvasRef.value?.focusItem(record.id)
    if (focusedSearch.value) searchMemory.selection = it.id
    if (mapOpen.value) {
      await nextTick()
      if (active()) resultPane.value?.querySelector('article.selected')?.scrollIntoView?.({ block: 'nearest' })
    }
    return !missingMarker.value
  } finally {
    if (seq === focusSeq) pendingFocus.value = null
  }
}
async function returnResults() {
  if (mapOpen.value) {
    const query = { ...route.query }
    delete query.view
    if (searchMemory.openedMap) return navigateBack(router)
    await router.replace({ path: route.path, query })
  }
  await nextTick(restoreOffset)
}
async function showMap(item) {
  saveOffset()
  const next = item ?? activeItem.value ?? (visibleResults.value.length === 1 ? mapped.value[0] : null)
  const ticket = ++focusSeq
  searchMemory.selection = next?.id ?? null
  if (!mapOpen.value) {
    searchMemory.openedMap = true
    await router.push({ path: route.path, query: { ...route.query, view: 'map' } })
  }
  if (ticket === focusSeq && next) await locateItem(next)
}
watch(
  () => [focusedSearch.value, mapOpen.value],
  async () => {
    if (focusedSearch.value && !mapOpen.value && userStore.isLoggedIn) {
      listMode.value = false
      mode.value = 'view'
      await nextTick()
      if (!searchMemory.submitted) searchInput.value?.focus()
      else restoreOffset()
    }
  },
  { immediate: true },
)

// 语音和文字登记共用预览；实际改放和新建分别调用位置事务与物品表单。
const aiDlg = ref(false)
const aiText = ref('')
const openAiRegister = () => {
  aiText.value = ''
  aiDlg.value = true
}

// ---- 语音输入:录音 → 转写 → 找物/放物(走 /ai/transcribe,当前家庭 ASR 模型) ----
const { recording: voiceRecording, start: voiceStart, stop: voiceStop } = useVoiceRecorder()
const voiceProcessing = ref(false)
let voiceTimer = null
let voiceMode = null,
  voiceSession = 0,
  openingMic = false
function cancelVoice() {
  ++voiceSession
  voiceMode = null
  clearTimeout(voiceTimer)
  if (voiceRecording.value) void voiceStop()
  if (!openingMic) voiceProcessing.value = false
}
function hideVoice() {
  if (document.hidden) cancelVoice()
}
watch(
  aiDlg,
  (open) => {
    if ((!open && voiceMode === 'put') || (open && voiceMode === 'search')) cancelVoice()
  },
  { flush: 'sync' },
)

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
  if (openingMic || document.hidden) return
  const current = ++voiceSession
  voiceMode = mode
  openingMic = voiceProcessing.value = true
  try {
    await voiceStart()
    if (!alive || voiceSession !== current || document.hidden || (mode === 'put' && !aiDlg.value)) {
      await voiceStop()
      return
    }
    clearTimeout(voiceTimer)
    voiceTimer = setTimeout(() => {
      if (voiceRecording.value && current === voiceSession) void finishVoice(mode)
    }, 10000)
  } catch {
    if (current === voiceSession && alive) ElMessage.warning(t('item.voiceDenied'))
  } finally {
    openingMic = voiceProcessing.value = false
  }
}
const finishVoice = async (mode) => {
  clearTimeout(voiceTimer)
  if (!voiceRecording.value) return
  voiceProcessing.value = true
  const account = identity.value,
    context = contextEpoch.value,
    current = voiceSession
  const input = mode === 'put' ? aiText : searchKeyword,
    previous = input.value
  try {
    const blob = await voiceStop()
    if (current !== voiceSession || !alive || document.hidden) return
    const file = new File([blob], 'voice.wav', { type: 'audio/wav' })
    const r = await aiApi.transcribe(file, null)
    if (
      !alive ||
      current !== voiceSession ||
      previous !== input.value ||
      identity.value !== account ||
      contextEpoch.value !== context ||
      (mode === 'put' && !aiDlg.value)
    )
      return
    const text = (r.text || '').trim()
    if (!text) {
      ElMessage.warning(t('item.voiceEmpty'))
      return
    }
    if (mode === 'put') {
      aiText.value = (previous + text).slice(0, 200)
    } else if (classifyVoice(text) === 'put') {
      // 语音里是「放」语义:进 AI 登记弹窗预填,人工确认后再落库(放物会改数据)
      aiText.value = text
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
    if (current === voiceSession) {
      voiceProcessing.value = false
      voiceMode = null
    }
  }
}
// 意图分流:问位置(找/哪)→找物;放置动词(放/摆/搁/塞/挂)→放物;其余默认找物
const classifyVoice = (text) => {
  const t = text || ''
  if (/找|哪/.test(t)) return 'find'
  if (/放|摆|搁|塞|挂/.test(t)) return 'put'
  return 'find'
}

// 所有入口共用同一表单。原始标点、时间和可见范围传完整，保存只发差异。
const openItem = (row = {}) => {
  if (canEditItem(row)) itemDialogRef.value?.open(row)
}
function onItemSaved({ id, before, body, previousVersion }) {
  if (!before.id || body.replaceAnchor || notice.value) {
    history.clear()
    return
  }
  if (!sameId(before.houseId, currentHouseId.value)) return
  if (!planReady.value || !followsPlanRevision(previousVersion, floorPlan.value.planVersion)) {
    history.clear()
    return
  }
  const fresh = floorPlan.value.items.find((it) => sameId(id, it.id))
  if (body.markSource && fresh) {
    if (!followsPlanRevision(before.locationVersion, fresh.locationVersion)) {
      history.clear()
      return
    }
    const mark = (x) => (isManual(x) ? { relX: x.relX, relY: x.relY, markSource: 'MANUAL' } : { markSource: 'NONE' })
    history.remember([{ type: 'item', id, before: mark(before), after: mark(fresh) }])
  }
}
const removeItem = async (row) => {
  if (!canEditItem(row) || !(await confirmAction(t('item.deleteItemConfirm')))) return
  await writes.write('remove', { expectedLocationVersion: normalizedItem(row).locationVersion }, row.id, {
    houseId: normalizedItem(row).houseId ?? null,
  })
  history.clear()
  pickedRows.value.delete(row.id)
  if (!notice.value) ElMessage.success(t('common.success'))
}

const openRoom = async (row) => {
  if (!houses.value.length) await loadHouses()
  roomDialogRef.value?.open(
    row
      ? { id: row.id, houseId: row.houseId, name: row.name, floor: row.floor, note: row.note }
      : { houseId: props.roomHouseFilter || currentHouseId.value, name: '', floor: currentFloor.value, note: '' },
  )
}
const onRoomSaved = async ({ floor, houseId, id, drawn, again }) => {
  history.clear()
  if (notice.value || houseId !== currentHouseId.value) return
  if (floor != null && floor !== currentFloor.value) await switchFloor(floor)
  floorTouched.value = true
  if (drawn && id && mode.value === 'edit') {
    if (again) {
      drawer.value = false
      tool.value = again
      pick(null)
      return
    }
    pick({ kind: 'room', id })
    await nextTick()
    canvasRef.value?.focusRoom(id)
  }
}
const removeRoom = async (row) => {
  const r = rooms.value.find((o) => o.id === row.id) ?? row
  if (
    await levelChange(
      { action: 'DELETE_ROOMS', floor: r.floor, roomIds: [r.id] },
      t('item.deleteRoomMoveLib') + ' ' + t('windowTools.noUndo'),
      null,
      r.houseId,
    )
  )
    pick(null)
}
async function batchDeleteRooms() {
  if (!selectedRoomIds.value.length) return
  if (
    await levelChange(
      { action: 'DELETE_ROOMS', roomIds: [...selectedRoomIds.value] },
      t('item.deleteRoomMoveLib') + ' ' + t('windowTools.noUndo'),
    )
  ) {
    roomSelectMode.value = false
    selectedRoomIds.value = []
    pick(null)
  }
}
const openFurniture = (row) => {
  furDialogRef.value?.open(
    row
      ? { id: row.id, roomId: row.roomId, name: row.name, type: row.type, note: row.note, _placed: row.x != null || row.y != null }
      : { roomId: props.roomFilter || null, name: '', type: t('windowTools.furn0'), note: '' },
  )
}
const onFurSaved = () => history.clear()
async function removeCabinet(row, back) {
  const f = furnitures.value.find((o) => o.id === row.id) ?? row
  const room = rooms.value.find((o) => o.id === f.roomId)
  const intent = { action: back ? 'LIBRARY' : 'DELETE' }
  let hint = back
    ? t('item.unplaceFurnitureConfirm')
    : t('windowTools.furnitureRemoveHint', { name: f.name }) + ' ' + t('windowTools.noUndo')
  if (room) {
    const info = await writes.preview({
      houseId: room.houseId,
      floor: room.floor,
      furnitureId: f.id,
      action: back ? 'LIBRARY' : 'DELETE_FURNITURE',
    })
    intent.previewId = info.previewId
    hint += ' ' + describeImpact(info)
  }
  if (!(await confirmAction(hint))) return
  await writes.write('placeFurniture', intent, row.id, { houseId: room?.houseId })
  history.clear()
  pick(null)
}
const removeFurniture = (row) => removeCabinet(row, false)
const unplaceFurniture = (row) => removeCabinet(row, true)

// 跨筛选保留选中时同时保留当时的版本。不可用最新版本替换旧选择。
const toggleSelect = () => {
  selectMode.value = !selectMode.value
  if (!selectMode.value) pickedRows.value.clear()
}
const togglePick = (it) => {
  if (!canEditItem(it)) return
  if (pickedRows.value.has(it.id)) pickedRows.value.delete(it.id)
  else pickedRows.value.set(it.id, { ...it })
}
const openBatchFurniture = (hidden = 0) => {
  if (!selectedIds.value.length) return ElMessage.warning(t('item.batchSelectFirst'))
  batchFurnDialogRef.value?.open([...pickedRows.value.values()], hidden)
}
const batchInCabinet = (rows, hidden) => batchFurnDialogRef.value?.open(rows, hidden)
const onBatchApplied = () => {
  pickedRows.value.clear()
  selectMode.value = false
  furnItemsDialogRef.value?.reset()
  history.clear()
}
const openHouse = (row) => {
  houseDialogRef.value?.open(row ? { id: row.id, name: row.name, address: row.address } : { name: '', address: '' })
}
const removeHouse = async (row) => {
  // 共享来的房子属于对方家庭,只能由房主家庭删;列表里也不给入口,直接调也不走
  if (row?.shared) return
  if (!(await confirmAction(t('item.deleteHouseConfirm')))) return
  await writes.write('removeHouse', {}, row.id, {
    houseId: row.id,
    after: () => {
      if (sameId(currentHouseId.value, row.id)) {
        currentHouseId.value = null
        loadedPlan.value = null
        floorPlan.value = { items: [], rooms: [], furnitures: [], scale: 100 }
      }
    },
  })
  if (!notice.value) ElMessage.success(t('common.success'))
}

watch(listMode, (v) => {
  if (!v && !listOrigin.value) loadFloorPlan()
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
  // 当前手势独占操作。拖动中按 Esc 只收回预览，松手不应再提交。
  if (canvasRef.value?.hasGesture()) {
    if (e.key === 'Escape') {
      e.preventDefault()
      canvasRef.value.interruptGesture()
    }
    return
  }
  if (e.key.startsWith('Arrow') && tool.value === 'select' && inspector.value && !e.target?.closest?.('button,[role=combobox]')) {
    const delta = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] }[e.key]
    if (delta) {
      e.preventDefault()
      const step = e.shiftKey ? delta.map((v) => v * 10) : delta
      if (chosenRoom.value) moveRoom(...step)
      else nudgeFurniture(...step)
    }
    return
  }
  if (e.key === 'Escape') {
    if (canvasRef.value?.closeSnaps()) return
    if (drawer.value || inspector.value) {
      pick(null)
      return
    }
    if (editingPoints.value || canvasRef.value?.rectFirst || pendingFurniture.value || preset.value) {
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
  if (!e.altKey && !e.ctrlKey && !e.metaKey && !e.repeat && ['v', 'r', 'p'].includes(key)) {
    e.preventDefault()
    selectTool({ v: 'select', r: 'draw-rect', p: 'draw-poly' }[key])
    return
  }
  if ((e.ctrlKey || e.metaKey) && ['z', 'y'].includes(key)) {
    e.preventDefault()
    stepEdit(key === 'y' || e.shiftKey)
  } else if (key === 'backspace' && editingPoints.value) {
    e.preventDefault()
    stepEdit(false)
  }
}
const unsavedItem = () => !!itemDialogRef.value?.dirty
const holdShell = inject('holdPageShell', null)
watch(
  () =>
    mode.value === 'edit' || inScene.value || listMode.value || unsavedItem() || !!viewing.value || mapOpen.value || focusedSearch.value,
  (active, _, cleanup) => {
    if (active && holdShell) cleanup(holdShell())
  },
  { immediate: true },
)
const leaveEditor = async () => {
  if (writes.busy.value || history.busy.value || structureBusy.value || levelBusy.value || reshaping.value) return false
  if (unsavedItem() && !(await confirmAction(t('windowTools.itemUnsaved')))) return false
  return confirmDiscard()
}
const warnUnsubmitted = (e) => {
  if (
    !unsavedItem() &&
    !editingPoints.value &&
    !canvasRef.value?.rectFirst &&
    !pendingFurniture.value &&
    !preset.value &&
    !writes.busy.value
  )
    return
  e.preventDefault()
  e.returnValue = ''
}
// 浏览器历史和移动壳共用返回事件。直接点击导航离开只处理未保存输入。
const entry = typeof window !== 'undefined' ? window.history.state : null
const origin =
  focusedSearch.value && entry?.itemOrigin === 'home'
    ? '/home'
    : focusedSearch.value && /^\/chat(?:\?|$)/.test(entry?.back || '')
      ? entry.back
      : null
async function backInEditor() {
  if (canvasRef.value?.hasGesture()) {
    canvasRef.value.interruptGesture()
    return
  }
  if (canvasRef.value?.closeSnaps()) return
  if (drawer.value || inspector.value) {
    pick(null)
    drawer.value = false
    return
  }
  if (tool.value !== 'select' || pendingFurniture.value || preset.value) {
    await selectTool('select')
    return
  }
  await toggleEdit()
}
useAppBack(() => {
  if (!alive || route.path !== '/item') return false
  if (writes.busy.value || history.busy.value || structureBusy.value || levelBusy.value || reshaping.value) return true
  const input = document.activeElement
  if (
    (mode.value === 'edit' || inScene.value || listMode.value || listOrigin.value) &&
    input?.matches('input,textarea,[contenteditable=true]')
  ) {
    input.blur()
    return true
  }
  if (inScene.value) {
    if (!sceneRef.value?.back()) void closeScene()
    return true
  }
  if (mode.value === 'edit') return backInEditor()
  if (listOrigin.value || listMode.value) {
    toggleList()
    return true
  }
  if (!focusedSearch.value) return false
  if (mapOpen.value && searchMemory.openedMap) {
    searchMemory.openedMap = false
    return false
  }
  if (!origin) return false
  if (origin === '/home' && searchMemory.submitted)
    searchMemory.resumeCard = { word: searchMemory.submitted, id: activeId.value ?? searchMemory.selection }
  return router.replace(origin)
})
onBeforeRouteLeave(leaveEditor)
onBeforeRouteUpdate(async () => {
  if (!(await leaveEditor())) return false
  if (mode.value === 'edit') {
    canvasRef.value?.cancelPending()
    mode.value = 'view'
    tool.value = 'select'
  }
  return true
})
onMounted(() => {
  compactBar.addEventListener('change', syncSearchWidth)
  loadHouses().then(async () => {
    if (!alive || !focusedSearch.value || !searchMemory.submitted || searchMemory.query.trim() !== searchMemory.submitted) return
    if (searchMemory.area === 'house' && houses.value.some((h) => sameId(searchMemory.house, h.id)))
      currentHouseId.value = houses.value.find((h) => sameId(searchMemory.house, h.id)).id
    await runSearch(true)
  })
  document.addEventListener('visibilitychange', checkOnResume)
  document.addEventListener('visibilitychange', hideVoice)
  window.addEventListener('pageshow', checkOnResume)
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('beforeunload', warnUnsubmitted)
})
onBeforeUnmount(() => {
  compactBar.removeEventListener('change', syncSearchWidth)
  saveOffset()
  alive = false
  searchSeq++
  searchAbort?.abort()
  cancelVoice()
  document.removeEventListener('visibilitychange', hideVoice)
  document.removeEventListener('visibilitychange', checkOnResume)
  window.removeEventListener('pageshow', checkOnResume)
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('beforeunload', warnUnsubmitted)
})

async function locateFromList(row) {
  if (!canLocate(row)) {
    viewing.value = row
    return
  }
  listOrigin.value = true
  clearSearch()
  searchResults.value = [row]
  listMode.value = false
  await nextTick()
  await locateItem(row)
}
defineExpose({
  locateFromList,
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
  openHouseShare: (row) => shareDialogRef.value?.open(row),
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
.summary-head,
.search-scopes {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.summary-head {
  justify-content: space-between;
}
.search-scopes {
  margin-top: 12px;
}
.search-scopes button,
.map-current-toggle {
  font: inherit;
  cursor: pointer;
  min-height: 36px;
  border: 0;
  color: var(--color-text);
  background: var(--color-card-2);
  border-radius: 8px;
  padding: 5px 10px;
  font-size: 13px;
}
.search-scopes button[aria-pressed='true'] {
  color: var(--color-brand);
  font-weight: 600;
  box-shadow: inset 0 0 0 1px currentColor;
}
.search-scopes button:disabled {
  opacity: 0.55;
  cursor: default;
}
.search-scopes button:focus-visible,
.map-current-toggle:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 2px;
}
.map-current-toggle {
  padding: 0 4px;
  max-width: 100%;
  text-align: left;
  background: transparent;
  overflow-wrap: anywhere;
}
.result-icon {
  display: grid;
  place-items: center;
  background: var(--color-card-2);
  border-radius: 11px;
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  color: var(--color-brand);
}
.result-icon svg,
.finder-empty svg {
  display: block;
  stroke: currentColor;
  fill: none;
  stroke-width: 1.55;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.finder-empty {
  padding: 22px 0 10px;
  text-align: center;
  overflow-wrap: anywhere;
}
.finder-empty svg {
  margin: 0 auto 15px;
  color: var(--color-brand);
  stroke-width: 2;
}
.finder-empty .el-button {
  margin: 10px 0 0;
  max-width: 100%;
  white-space: normal;
  height: auto;
  min-height: 36px;
}
.result-register {
  margin-top: 10px;
}
.record-photo {
  width: 100%;
  max-height: 30dvh;
  object-fit: contain;
}
.record-note {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.accuracy {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.search-summary article .accuracy {
  display: block;
  margin-top: 3px;
}
.search-summary article strong {
  font-size: 16px;
}
.search-summary article .result-icon,
.search-summary article img {
  align-self: flex-start;
  margin-top: 3px;
}
.search-summary article > [type='button']:focus-visible {
  outline: 2px solid currentColor;
  outline-offset: 3px;
}
@media (max-width: 480px) {
  .search-summary.card {
    padding-inline: 12px;
  }
  .search-summary .search-scopes button {
    min-height: 44px;
  }
  .search-summary article .result-icon,
  .search-summary article img {
    width: 36px;
    height: 36px;
  }
  .search-summary.card article > button.el-button {
    padding-inline: 7px;
    min-height: 44px;
  }
}
@media (max-width: 350px) {
  .search-summary.card article {
    gap: 7px;
  }
  .search-summary.card article .result-icon {
    display: none;
  }
}
.search-summary article > div > p {
  margin-bottom: 0;
}
.search-summary article b {
  display: block;
  line-height: 1.55;
  margin-top: 3px;
}
.search-summary {
  padding: 16px;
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
  flex-shrink: 0;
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
.search-summary article > button.el-button {
  line-height: 1.45;
  flex-shrink: 0;
  padding: 4px;
  white-space: normal;
  max-width: min(105px, 40%);
  height: auto;
  min-height: 44px;
  padding-inline: 8px;
  border: 1px solid var(--color-border);
  font-size: 13px;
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
    max-height: 100%;
    overflow: auto;
  }
}
/* Teleport 的根元素由 PageToolbar 持有，宽度必须受实际插槽约束。 */
:global(.gc-pin > .fp-topbar) {
  width: 100%;
  min-width: 0;
}
:global(.gc-main .fp-page > .fp-topbar) {
  background: var(--color-card);
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}
@media (min-width: 769px) {
  .fp-search {
    min-width: 0;
    flex: 1 1 240px;
    max-width: 420px;
  }
  .fp-house {
    min-width: 0;
    flex: 0 1 180px;
  }
  .fp-top-actions {
    flex-shrink: 0;
  }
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
.fp-list-label {
  flex: 1;
  min-width: 0;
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
.fp-status button {
  min-height: 44px;
}
.fp-status {
  text-align: center;
}
.fp-empty-text {
  margin-top: 16px;
  font-size: 15px;
  color: var(--color-text-secondary);
}
.fp-guide {
  position: absolute;
  inset: 12px 12px 66px;
  margin: auto;
  padding: clamp(8px, 2vw, 18px);
  height: fit-content;
  max-height: calc(100% - 78px);
  max-width: 460px;
  overflow: auto;
  overscroll-behavior: contain;
  text-align: center;
  z-index: var(--z-content);
  display: grid;
  gap: 10px;
}
.fp-guide:has(~ .fp-floors:not(.compact)) {
  left: 60px;
}
.fp-guide-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: stretch;
  justify-content: center;
  gap: 8px;
  margin-top: 4px;
}
.fp-guide-actions button {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  justify-content: center;
  flex: 1 0 42%;
  min-height: 44px;
  padding: 8px;
  border-radius: 12px;
  background: var(--color-card);
  color: var(--color-text);
  border: 1px solid var(--color-border);
  cursor: pointer;
  font: inherit;
  font-size: 14px;
}
.fp-guide-actions .start-room {
  color: var(--color-brand-text);
  background: var(--color-brand);
  border-color: var(--color-brand);
}
.fp-guide-actions button:is(:hover, :focus-visible) {
  outline: 2px solid var(--color-brand);
  outline-offset: 2px;
}
.fp-guide-actions svg {
  width: 18px;
  flex-shrink: 0;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.75;
  stroke-linecap: round;
  stroke-linejoin: round;
}
@media (max-width: 380px) {
  .fp-guide-actions button {
    flex-basis: 100%;
  }
}
@media (max-height: 450px) {
  .fp-guide {
    inset: 4px 60px;
    max-height: calc(100% - 8px);
    padding: 4px;
    gap: 4px;
  }
  .fp-guide-text {
    display: none;
  }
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
.edit-actions svg,
.extra-actions svg {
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
  width: 244px;
  min-height: 0;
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
  z-index: var(--z-content);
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
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
  font-size: 12px;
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
  grid-template-columns: repeat(3, minmax(0, 1fr));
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
.select-side,
.close-tools,
.place-entry {
  color: inherit;
  background: transparent;
  border: 0;
  text-align: start;
  padding: 4px;
  cursor: pointer;
  min-height: 34px;
}
.select-side.active,
.select-side:hover,
.place-entry {
  color: var(--color-brand);
  font-weight: 600;
}
.close-tools {
  color: var(--color-text-secondary);
  order: 3;
  min-width: 40px;
  text-align: center;
  font-size: 22px;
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
.fp-side-check :deep(.el-checkbox__input) {
  margin-right: 0;
}
.fp-side-check :deep(.el-checkbox__label) {
  padding-left: 0;
}
/* 手机横屏可能宽于 768px，浮动操作始终跟随实际外壳。 */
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
    min-width: 44px;
    min-height: 44px;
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
.touch-helpers {
  display: none;
}
@media (max-width: 675px) {
  .touch-helpers {
    display: flex;
    align-items: center;
    gap: 5px;
    margin-bottom: 8px;
  }
  .touch-helpers button {
    cursor: pointer;
    min-height: 38px;
    min-width: 40px;
    flex: auto;
    background: var(--color-card-2);
    color: var(--color-text);
    border: 1px solid var(--color-border);
    border-radius: 9px;
  }
  .touch-helpers [aria-pressed='true'] {
    color: var(--color-brand);
    border-color: currentColor;
  }
}
.dialog-host {
  display: contents;
}
.image-tools {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
}
.image-tools :deep(.el-button) {
  margin: 0;
  padding: 4px 6px;
  font-size: 12px;
}
.undo-reshape {
  font-weight: 600;
  color: var(--color-brand);
}
.changed-objects.write-notice {
  color: var(--color-text);
  padding-block: 0;
  gap: 0;
}
.changed-objects > span {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
  max-height: 3em;
  overflow: auto;
}
.changed-objects .el-button {
  min-width: 44px;
  min-height: 44px;
  margin: 0;
  padding-inline: 6px;
}
.write-notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  flex-shrink: 0;
  font-size: 13px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 4px 10px;
  color: var(--el-color-warning);
  background: var(--color-card);
}
.fp-main {
  min-height: 0;
  min-width: 0;
}
.fp-main.editing-plan {
  border: 1px solid var(--color-border);
}
.fp-side-body {
  overscroll-behavior: contain;
  scrollbar-width: thin;
}
.fp-side-row :deep(.el-button) {
  min-width: 26px;
  padding: 4px;
}
.fp-preset {
  min-width: 0;
  font: inherit;
  color: var(--color-text);
  border-style: solid;
}
.fp-preset small {
  color: var(--color-text-secondary);
  font-size: 11px;
  line-height: 1.35;
  font-weight: 500;
  overflow-wrap: anywhere;
  letter-spacing: -0.15px;
  font-variant-numeric: tabular-nums;
}
.fp-preset-name {
  font-size: 12px;
  line-height: 1.2;
  overflow-wrap: anywhere;
}
.fp-edit-strip .extra-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 3px;
  flex-shrink: 0;
}
.fp-edit-strip .extra-actions button {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.fp-edit-strip .extra-actions .drawer-switch {
  display: none;
}
.fp-edit-strip .draft-info {
  min-width: 0;
  flex-wrap: wrap;
}
.draft-info > span {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  min-width: 0;
}
.draft-info [role='alert'] {
  font-weight: 600;
}
.fp-edit-strip button:focus-visible,
.fp-sidebar button:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: -2px;
}
@media (min-width: 900px) and (max-width: 1199px) {
  .fp-main.has-inspector .fp-sidebar {
    display: none;
  }
  .fp-edit-strip:has(+ .has-inspector) .extra-actions .drawer-switch {
    display: flex;
  }
}
@media (max-width: 899px) {
  .fp-edit-strip .extra-actions .drawer-switch {
    display: flex;
    background: rgba(var(--color-brand-rgb), 0.1);
    color: var(--color-brand);
  }
  .fp-main.editing-plan .fp-sidebar {
    display: none;
  }
  .fp-main.editing-plan.show-tools .fp-sidebar {
    display: flex;
    width: min(42%, 254px);
  }
  .fp-side-row button {
    min-height: 44px;
  }
  .fp-side-row .fp-side-icons :deep(.el-button) {
    min-width: 40px;
    min-height: 44px;
  }
  .fp-side-row .fp-side-check {
    width: 24px;
    min-height: 44px;
  }
  .fp-tools :deep(.el-button) {
    min-height: 44px;
  }
  .fp-side-tab {
    min-height: 44px;
  }
  .fp-edit-strip .edit-actions {
    width: auto;
    flex: 1;
    justify-content: flex-start;
    scrollbar-width: thin;
    min-width: 0;
  }
  .fp-edit-strip .edit-actions,
  .fp-edit-strip .extra-actions {
    gap: 2px;
  }
  .fp-edit-strip button {
    padding-inline: 6px;
    min-width: 32px;
    min-height: 38px;
    justify-content: center;
  }
}
@media (max-width: 899px) and (orientation: portrait), (max-width: 600px) and (min-height: 470px) {
  .fp-main.editing-plan {
    flex-direction: column;
  }
  .fp-main.editing-plan.show-tools .fp-sidebar {
    order: 2;
    width: 100%;
    flex: 0 0 62%;
    border-right: 0;
    border-top: 1px solid var(--color-border);
    border-radius: 14px 14px 0 0;
  }
  .fp-side-body {
    padding-bottom: max(18px, env(safe-area-inset-bottom));
  }
  .fp-presets {
    grid-template-columns: repeat(auto-fit, minmax(68px, 1fr));
  }
}
@media (max-width: 675px) {
  .fp-edit-strip .edit-actions {
    justify-content: space-between;
  }
  .fp-edit-strip .extra-actions button:not(.drawer-switch) {
    display: none;
  }
  .fp-edit-strip .extra-actions .drawer-switch svg {
    display: none;
  }
  .fp-edit-strip .draw-action svg {
    display: none;
  }
  .fp-edit-strip .edit-actions:lang(en) .draw-action svg {
    display: block;
  }
  .fp-edit-strip .edit-actions:lang(en) .draw-action span {
    display: none;
  }
  .fp-edit-strip .tool-divider {
    display: none;
  }
  .fp-edit-strip button {
    min-width: clamp(34px, 11vw, 44px);
    min-height: 44px;
    padding-inline: 4px;
  }
  .fp-topbar:has(.edit-fit) .fp-edit-btn,
  .fp-topbar:has(.edit-fit) .el-button.edit-fit {
    height: 44px;
    min-width: 44px;
    flex-shrink: 0;
  }
  .fp-topbar:has(.edit-fit) .fp-edit-btn {
    padding-inline: 6px;
  }
  .fp-topbar:has(.edit-fit) .fp-house :deep(.el-select__wrapper),
  .fp-topbar:has(.edit-fit) .fp-level-picker :deep(.el-select__wrapper) {
    height: 44px;
    padding-inline: 7px;
  }
  .fp-topbar:has(.edit-fit) .fp-level-picker {
    width: 62px;
  }
  .fp-edit-strip .draft-info {
    font-size: 12px;
  }
}
@media (max-width: 370px) {
  .fp-edit-strip .edit-actions {
    gap: 0;
  }
  .fp-edit-strip button {
    min-width: 30px;
    padding-inline: 4px;
  }
}
@media (max-height: 469px) and (orientation: landscape) {
  .fp-edit-strip {
    padding-block: 1px;
    gap: 2px;
  }
  .fp-edit-strip button {
    min-height: 32px;
  }
  .fp-edit-strip .edit-actions {
    flex: 0 1 auto;
  }
  .fp-edit-strip .edit-actions .draw-action span {
    display: none;
  }
  .fp-edit-strip .edit-actions .draw-action svg {
    display: block;
  }
  .fp-edit-strip .draft-info {
    width: auto;
    flex: 1;
    justify-content: flex-end;
    gap: 3px;
  }
  .fp-edit-strip .draft-info > span {
    font-size: 11px;
  }
}
.studio-rail {
  display: none;
}
.fp-main.editing-plan {
  border-radius: 16px;
  box-shadow: 0 2px 6px #4337250a;
}
.fp-side-name.select-side:has(small) {
  display: grid;
  text-align: left;
  overflow: hidden;
  padding-block: 5px;
}
.fp-side-name small {
  overflow-wrap: anywhere;
  white-space: normal;
  color: var(--color-text-secondary);
  font-size: 0.77rem;
  line-height: 1.55;
}
.fp-edit-strip.card {
  box-shadow: none;
  background: var(--color-card);
  border-radius: 13px;
  border: 1px solid var(--color-border);
  margin-bottom: 6px;
}
.fp-edit-strip button[aria-pressed='true'],
.fp-floor.on {
  background: #205b4c;
  color: white;
}
.fp-edit-strip .extra-actions button[aria-pressed='true'] {
  color: #235747;
  background: #e1eee6;
}
.fp-floors .fp-floor {
  width: 44px;
  height: 44px;
  min-height: 44px;
  border-radius: 12px;
}
.fp-floors {
  max-height: calc(100% - 88px);
  overflow: auto;
  overscroll-behavior: contain;
}
.fp-main .fp-floors.compact {
  max-width: calc(100% - 100px);
  max-height: none;
  overflow: visible;
}
.fp-floor-choice {
  min-height: 44px;
  min-width: 72px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
  color: var(--color-text);
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.1);
  padding: 0 8px;
  font: inherit;
  font-weight: 600;
  cursor: pointer;
}
.fp-floor-choice:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 3px;
}
.fp-main .fp-floor {
  flex-shrink: 0;
  min-width: 44px;
  width: auto;
  padding-inline: 8px;
}
.fp-edit-btn.el-button {
  --el-button-bg-color: #205b4c;
  --el-button-border-color: #205b4c;
  --el-button-text-color: white;
}
.fp-results {
  max-height: min(37%, 27rem);
}
.fp-result-text small {
  color: var(--color-text-secondary);
}
.fp-search :deep(.el-input__inner) {
  min-width: 0;
}
.fp-main.editing-plan {
  container: plan / inline-size;
}
.sheet-total,
.step-button span {
  display: none;
}
@media (min-width: 1200px) {
  .editing-plan.has-inspector .fp-sidebar {
    display: none;
  }
  .fp-edit-strip:has(+ .has-inspector) .extra-actions .drawer-switch {
    display: flex;
  }
}
@container drafting (min-width: 940px) {
  .editing-plan .fp-sidebar {
    order: 2;
    border-right: 0;
    border-inline-start: 1px solid var(--color-border);
    width: 276px;
  }
  .fp-edit-strip .edit-actions :is(.draw-action, .size-entry, .tool-divider),
  .fp-edit-strip:has(+ .fp-main) .extra-actions .drawer-switch {
    display: none;
  }
  .fp-edit-strip .step-button span {
    display: inline;
  }
  .sheet-total {
    display: inline-flex;
    align-items: center;
    border-inline-end: 1px solid var(--color-border);
    padding: 2px 14px 2px 5px;
    margin-inline-end: 4px;
    white-space: nowrap;
    font-variant-numeric: tabular-nums;
  }
  .studio-rail {
    display: flex;
    flex-direction: column;
    align-items: stretch;
    width: 76px;
    flex-shrink: 0;
    border-inline-end: 1px solid var(--color-border);
    padding: 10px 6px;
    gap: 6px;
    background: var(--color-card);
    overflow-y: auto;
    scrollbar-width: thin;
  }
  .studio-rail button {
    display: grid;
    place-items: center;
    gap: 5px;
    font: inherit;
    font-size: 0.81rem;
    min-height: 62px;
    padding: 8px 0;
    background: none;
    color: var(--color-text);
    border-radius: 13px;
    border: none;
    cursor: pointer;
    overflow-wrap: anywhere;
  }
  .studio-rail button:hover,
  .studio-rail button[aria-pressed='true'] {
    color: #195745;
    background: #e3efe8;
  }
  .studio-rail button:disabled {
    opacity: 0.5;
    cursor: default;
  }
  .studio-rail svg {
    width: 21px;
    height: 21px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.75;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
  .fp-main .fp-canvas {
    min-width: 0;
  }
  .studio-rail button:focus-visible {
    outline: 2px solid var(--color-brand);
    outline-offset: -2px;
  }
}
@media (max-width: 899px) and (orientation: portrait), (max-width: 600px) and (min-height: 470px) {
  .fp-edit-strip.card {
    order: 10;
    margin: 5px 0 0;
    gap: 3px;
    padding: 3px;
  }
  .fp-edit-strip .edit-actions {
    gap: 1px;
    flex: 1;
  }
  .fp-edit-strip button,
  .fp-edit-strip .extra-actions button {
    min-width: 44px;
    min-height: 44px;
    padding-inline: 5px;
  }
  .fp-edit-strip .draw-action {
    display: flex;
    gap: 2px;
    flex-direction: column;
    font-size: 0.78rem;
  }
  .fp-edit-strip .edit-actions .draw-action svg {
    display: block;
  }
  .fp-edit-strip .edit-actions .size-small {
    display: block;
  }
  .fp-edit-strip .edit-actions .draw-action span {
    display: block;
  }
  .fp-edit-strip .draft-info {
    order: -1;
  }
  .fp-edit-strip .draft-info button {
    min-height: 40px;
  }
  .fp-edit-strip .edit-actions:lang(en) .draw-action span {
    display: none;
  }
  .fp-edit-strip:has(.draft-info) .edit-actions {
    flex: 1 1 100%;
    justify-content: space-around;
  }
}
@media (max-width: 360px) {
  .fp-edit-strip .edit-actions {
    gap: 0;
  }
  .fp-edit-strip .edit-actions .draw-action span,
  .fp-edit-strip .extra-actions .drawer-switch span {
    display: none;
  }
  .fp-edit-strip .edit-actions .draw-action svg {
    display: block;
  }
  .fp-edit-strip.card {
    padding-inline: 1px;
    gap: 0;
  }
  .fp-edit-strip .extra-actions .drawer-switch svg {
    display: block;
  }
  .fp-edit-strip .extra-actions .drawer-switch {
    display: grid;
    place-items: center;
  }
}
@media (min-width: 320px) and (max-width: 350px) {
  .fp-edit-strip.card {
    margin-inline: min(0px, calc((100% - 312px) / 2));
  }
}
@media (max-height: 469px) and (orientation: landscape) {
  .fp-edit-strip button {
    min-height: 44px;
    min-width: 44px;
  }
}
.fp-edit-strip .draft-metrics {
  display: flex;
  flex-wrap: wrap;
  column-gap: 9px;
  row-gap: 0;
  font-variant-numeric: tabular-nums;
}
.fp-edit-strip .draft-metrics .closing-distance {
  font-size: 0.77rem;
}
@media (max-width: 675px) {
  .fp-edit-strip .draft-info > .draft-metrics {
    line-height: 1.45;
    overflow-wrap: anywhere;
    white-space: normal;
  }
}
/* 兼容移动端外壳、触屏电脑及长辈模式。选择器和按钮共用整行触控高度。 */
.fp-topbar > .el-button.el-button--primary,
.fp-topbar .fp-top-actions .el-button,
.fp-topbar > .el-button.edit-fit,
.fp-topbar > .el-button.fp-voice {
  min-height: 44px;
  min-width: 44px;
}
.fp-topbar .fp-house :deep(.el-select__wrapper),
.fp-topbar .fp-level-picker :deep(.el-select__wrapper),
.fp-topbar .fp-search :deep(.el-input__wrapper) {
  min-height: 44px;
}
.fp-edit-strip button,
.fp-edit-strip .extra-actions button {
  min-width: 44px;
  min-height: 44px;
}
@media (max-width: 430px) {
  .fp-topbar .el-button.fp-map-action {
    width: 44px;
    flex: 0 0 44px;
    margin-inline: 0;
    padding-inline: 0;
    font-size: 17px;
  }
  .fp-topbar .fp-search-on-map :deep(.el-input__wrapper) {
    padding-inline: 7px;
  }
  .fp-topbar:has(.fp-search:focus-within) .fp-house {
    display: none;
  }
  .fp-search:focus-within :deep(.el-input__inner) {
    font-size: 16px;
  }
}
@media (max-width: 359px) {
  .fp-topbar:has(.fp-search-result) .fp-house {
    display: none;
  }
}
@media (max-width: 380px) {
  .fp-search :deep(.el-input__prefix) {
    display: none;
  }
  .fp-search :deep(.el-input__wrapper) {
    padding-inline: 7px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .fp-voice.recording {
    animation: none;
  }
}
</style>
