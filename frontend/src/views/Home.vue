<!-- 首页:自由布局仪表盘(组件大小/位置自由摆放,不吸附栅格),编辑模式可拖拽/缩放/增删组件 -->
<template>
  <!-- 老人模式:不渲染自由布局仪表盘,只给大字常用入口与今日安排 -->
  <ElderHome v-if="isElder" />
  <div v-else ref="root" class="home-page" :class="{ 'edit-mode': editMode, 'compact-dashboard': compact }">
    <PhotoViewer v-model:visible="viewerVisible" :photos="sevenDayPhotos" :initial-index="viewerIdx" />

    <!-- 分享落地:被分享家庭的封面门脸(自己家不挂),卡片区整体下移让位 -->
    <FamilyCoverBanner v-if="showDoorSign" :family="family" :height="doorSignH" class="door-sign" :style="doorSignStyle" />

    <!-- 编辑模式工具栏 -->
    <Transition name="fade">
      <div v-if="editMode" class="edit-toolbar">
        <span class="edit-label">{{ $t('home.dashboard.editHint') }}</span>
        <el-button size="small" @click="resetLayout">{{ $t('home.dashboard.resetLayout') }}</el-button>
        <el-button size="small" type="primary" @click="finishEdit">{{ $t('home.dashboard.done') }}</el-button>
      </div>
    </Transition>

    <!-- 组件 -->
    <template v-for="w in displayedWidgets" :key="w.uid">
      <div
        v-a11y-click
        class="dash-card"
        :class="[w.id, { 'edit-active': editMode, dragging: w._dragging, 'h-1': tinyCard(w) }]"
        :style="cardStyle(w)"
        :data-widget-uid="w.uid"
        @mouseenter="onCardEnter(w)"
        @mouseleave="onCardLeave"
        @pointerdown="onCardPointerDown($event, w)"
        @click="bringToFront(w)"
      >
        <div v-if="!compact" class="drag-bar" @pointerdown="onDragStart($event, w)"><span class="grip"></span></div>
        <button v-if="editMode" :aria-label="$t('common.delete') + ' ' + widgetLabel(w.id)" class="del-btn" @click.stop="removeWidget(w)">
          ✕
        </button>
        <div v-if="!compact" class="resize-corner" @pointerdown.stop="onResizeStart($event, w)"></div>

        <div class="card-inner">
          <!-- 家人动态 -->
          <template v-if="w.id === 'feed'">
            <div class="card-head">{{ $t('home.familyFeed') }}</div>
            <div class="card-scroll">
              <div v-if="!feeds.length" class="empty-hint">{{ $t('home.dashboard.noFeed') }}</div>
              <div v-for="(f, i) in feeds.slice(0, nFeed(w))" :key="i" class="feed-row" v-a11y-click @click="!editMode && goFeed(f)">
                <el-avatar :size="36" :src="f.authorAvatar" class="feed-avatar">{{ (f.authorName || 'U').charAt(0) }}</el-avatar>
                <div class="feed-content">
                  <div class="feed-nick">{{ f.authorName || $t('feed.authorFallback') }}</div>
                  <div class="feed-bubble">
                    <div class="bubble-type">{{ feedTypeLabel(f.type) }}</div>
                    <div class="bubble-body">{{ feedSummary(f) }}</div>
                    <div class="bubble-time">{{ formatTime(f.createdAt) }}</div>
                  </div>
                </div>
              </div>
            </div>
          </template>

          <!-- 悬赏任务 -->
          <template v-else-if="w.id === 'task'">
            <div class="card-head">{{ $t('home.dashboard.taskReward') }}</div>
            <div class="card-scroll">
              <div v-if="!tasks.length" class="empty-hint">{{ $t('home.noTasks') }}</div>
              <div
                v-for="t in tasks.slice(0, nTask(w))"
                :key="t.id"
                class="task-row"
                v-a11y-click
                @click="!editMode && $router.push('/task')"
              >
                <span class="task-reward">{{ rewardIcon(t.rewardType) }}</span>
                <div class="task-info">
                  <div class="task-title">{{ t.title }}</div>
                  <div class="task-meta"><span class="task-status-dot" :class="'s-' + t.status"></span>{{ taskStatusLabel(t.status) }}</div>
                </div>
              </div>
            </div>
          </template>

          <!-- 今日 -->
          <template v-else-if="w.id === 'today'">
            <div class="card-head">{{ $t('home.dashboard.today') }}</div>
            <div class="card-scroll">
              <div class="today-points">
                <div class="tp-item" v-a11y-click @click="!editMode && $router.push('/points')">
                  <span class="tp-num">{{ pointsStats.balance ?? 0 }}</span
                  ><span class="tp-label">{{ $t('home.dashboard.points') }}</span>
                </div>
                <div class="tp-item" v-a11y-click @click="!editMode && $router.push('/points')">
                  <span class="tp-num">{{ pointsStats.streak ?? 0 }}</span
                  ><span class="tp-label">{{ $t('home.dashboard.streak') }}</span>
                </div>
                <el-button size="small" type="primary" round :disabled="pointsStats.checkedToday" @click="doCheckin">{{
                  pointsStats.checkedToday
                    ? $t('home.dashboard.checkedIn')
                    : $t('home.dashboard.checkin', { n: pointsStats.todayPoints ?? 5 })
                }}</el-button>
              </div>
              <template v-if="nReminder(w) > 0">
                <div class="today-reminders">
                  <div v-if="!reminders.length" class="empty-hint">{{ $t('home.dashboard.noReminder') }}</div>
                  <div
                    v-for="r in reminders.slice(0, nReminder(w))"
                    :key="r.key"
                    class="today-reminder"
                    v-a11y-click
                    @click="!editMode && $router.push('/plan?tab=today')"
                  >
                    <span class="tr-dot" :class="r.kind"></span>
                    <span class="tr-title">{{ r.title }}</span>
                    <span v-if="r.overdueDays" class="tr-overdue">{{ $t('plan.today.overdue', { n: r.overdueDays }) }}</span>
                    <span class="tr-kind" :class="r.kind">{{
                      r.kind === 'plan' ? $t('plan.tagPlan') : r.kind === 'task' ? $t('plan.tagTodo') : $t('plan.tagReminder')
                    }}</span>
                    <span class="tr-time">{{ r.time }}</span>
                  </div>
                </div>
              </template>
            </div>
          </template>

          <!-- 天气:AI 生图底图(巨大档)+ 图标/温度/高低温/文字;巨大档追加「未来三天 + 湿度/风力/PM2.5」;点击进天气详情页 -->
          <template v-else-if="w.id === 'weather'">
            <div v-if="tierOf(w) === 'XL'" class="weather-bg">
              <div v-if="weatherBg" class="weather-bg-img" :style="{ backgroundImage: `url(${weatherBg})` }"></div>
              <div class="weather-bg-grad"></div>
            </div>
            <div class="card-head">{{ $t('home.dashboard.weather') }}</div>
            <div v-a11y-click class="card-scroll weather-scroll weather-clickable" @click="!editMode && $router.push('/weather')">
              <div v-if="weather" class="weather-main">
                <div class="weather-city">{{ weather.city || '济南' }}</div>
                <div class="weather-current">
                  <i v-if="weather.iconCode" :class="'qi-' + weather.iconCode" class="weather-icon-float"></i>
                  <span class="weather-temp-large">{{ weather.temp }}<span class="temp-unit">°</span></span>
                  <span v-if="tierOf(w) !== 'S' && (todayHigh != null || todayLow != null)" class="weather-hilo">
                    <span class="wh-item wh-hi">↑ {{ todayHigh ?? '-' }}°</span>
                    <span class="wh-item wh-lo">↓ {{ todayLow ?? '-' }}°</span>
                  </span>
                </div>
                <div v-if="tierOf(w) !== 'S'" class="weather-condition">{{ weatherText }}</div>
                <!-- 巨大档:湿度/风力/PM2.5 关键指标(非巨大档不展示,避免同质化数据堆叠) -->
                <div v-if="tierOf(w) === 'XL'" class="weather-metrics">
                  <div class="wm-cell">
                    <span class="wm-k">{{ $t('home.dashboard.humidity') }}</span
                    ><span class="wm-v">{{ humidityText }}</span>
                  </div>
                  <div class="wm-cell">
                    <span class="wm-k">{{ $t('home.dashboard.wind') }}</span
                    ><span class="wm-v">{{ windText }}</span>
                  </div>
                  <div class="wm-cell">
                    <span class="wm-k">PM2.5</span><span class="wm-v">{{ pm25Text }}</span>
                  </div>
                </div>
                <!-- 预报:巨大档「未来三天」(不含今天,避免与顶部实况重复);大档「3 天」 -->
                <div v-if="showForecast(w)" class="weather-forecast">
                  <div v-for="d in forecastDays(w)" :key="d.fxDate" class="wf-row">
                    <span class="wf-date">{{ fmtForecastDate(d.fxDate) }}</span>
                    <i :class="'qi-' + (d.iconDay || '')" class="wf-icon"></i>
                    <span class="wf-range">{{ d.tempMin }}°~{{ d.tempMax }}°</span>
                  </div>
                </div>
              </div>
              <div v-else class="weather-loading-text">{{ $t('home.dashboard.weatherLoading') }}</div>
            </div>
          </template>

          <!-- 纪念日 -->
          <template v-else-if="w.id === 'anni'">
            <div class="card-head">{{ $t('home.upcomingEvents') }}</div>
            <div class="card-scroll">
              <div
                v-for="(a, i) in anniversaries.slice(0, nAnni(w))"
                :key="i"
                class="anni-row"
                v-a11y-click
                @click="!editMode && $router.push('/plan?tab=anniversary')"
              >
                <div class="anni-info">
                  <div class="anni-name">
                    {{ a.label }}
                    <span v-if="a.sharedFrom" class="anni-shared">{{ sharedFromText(a.sharedFrom) }}</span>
                  </div>
                  <div class="anni-date">{{ a.date }}</div>
                </div>
                <div class="anni-days">
                  <span class="days-num">{{ a.days }}</span
                  ><span class="days-unit">{{ $t('home.dashboard.dayUnit') }}</span>
                </div>
              </div>
            </div>
          </template>

          <!-- 今日推荐 -->
          <template v-else-if="w.id === 'recipe'">
            <div class="card-head">{{ $t('home.dashboard.recipes') }}</div>
            <div class="card-scroll">
              <div v-if="todayRecipes.length" class="recipe-list">
                <router-link v-for="r in todayRecipes.slice(0, nRecipe(w))" :key="r.id" :to="`/kitchen/recipe/${r.id}`" class="recipe-item">
                  <img v-if="r.coverImage" :src="r.coverImage" :alt="r.name" class="recipe-cover" />
                  <div v-else class="recipe-cover placeholder">🍳</div>
                  <span class="recipe-name">{{ r.name }}</span>
                </router-link>
              </div>
              <div v-else class="widget-empty">
                {{ $t('home.dashboard.noRecipes') }}
                <div class="widget-empty-hint">{{ $t('home.dashboard.goKitchen') }}</div>
              </div>
            </div>
            <router-link to="/kitchen" class="card-more">{{ $t('home.dashboard.viewRecipes') }}</router-link>
          </template>

          <!-- 寻物(item 页缩小版):搜索 + 只读户型图(自适应大小)· 命中放大居中 + 上/下一个 -->
          <template v-else-if="w.id === 'search'">
            <div class="card-head">{{ $t('home.dashboard.searchItems') }}</div>
            <div class="card-scroll search-scroll">
              <div class="search-input-row">
                <el-input
                  v-model="itemKeyword"
                  :placeholder="$t('home.dashboard.searchPlaceholder')"
                  clearable
                  @keyup.enter="searchItems"
                  @clear="clearItemSearch"
                >
                  <template #prefix
                    ><el-icon><Search /></el-icon
                  ></template>
                </el-input>
                <button
                  v-if="tierOf(w) === 'L' || tierOf(w) === 'XL'"
                  :class="['voice-btn', { on: voiceListening }]"
                  type="button"
                  :title="voiceListening ? $t('home.dashboard.stop') : $t('home.dashboard.voiceSearch')"
                  @click="toggleVoice"
                >
                  <el-icon><Microphone /></el-icon>
                </button>
              </div>
              <div class="fp-wrap">
                <FloorPlanCanvas
                  ref="fpCanvasRef"
                  v-if="hasFloorPlan"
                  mode="view"
                  :rooms="homeFloorPlan.rooms"
                  :furnitures="homeFloorPlan.furnitures"
                  :items="homeFloorPlan.items"
                  :image-url="homeFloorPlan.imageUrl"
                  :opacity="floorPlanOpacity"
                  :highlight-item-ids="fpHighlight"
                  :scale="homeFloorPlan.scale || 100"
                  :image-transform="floorPlanImg"
                  :fit-key="fpFitKey"
                  :show-thumb="false"
                />
                <div v-else class="fp-no-plan">{{ $t('home.dashboard.noFloorPlan') }}</div>
                <!-- 当前命中物品 -->
                <button
                  v-if="currentMatch"
                  class="fp-match-chip"
                  :title="compactPlace(currentMatch)"
                  @click.stop="openItemResult(currentMatch)"
                >
                  <span class="fm-name">{{ currentMatch.name }}<em v-if="searchSource === 'ai'" class="fm-src">✨ AI</em></span>
                  <span class="fm-loc">{{ compactPlace(currentMatch) || $t('windowTools.noLocation') }}</span>
                </button>
                <!-- 搜索进行/无结果提示(与物品定位页语义一致) -->
                <div v-if="aiSearching" class="fp-search-hint">{{ $t('home.dashboard.aiSearching') }}</div>
                <div v-else-if="searched && !searchResults.length" class="fp-search-hint">
                  {{ itemFindError ? $t('windowTools.' + itemFindError) : $t('home.dashboard.noItemHit') }}
                </div>
                <!-- 上/下一个 命中导航(左右箭头) -->
                <div v-if="searchResults.length > 1" class="fp-nav">
                  <button class="fp-nav-btn" :disabled="matchIdx <= 0" @click="prevMatch" :aria-label="$t('home.dashboard.prevMatch')">
                    ‹
                  </button>
                  <span class="fp-nav-count">{{ matchIdx + 1 }} / {{ searchResults.length }}</span>
                  <button
                    class="fp-nav-btn"
                    :disabled="matchIdx >= searchResults.length - 1"
                    @click="nextMatch"
                    :aria-label="$t('home.dashboard.nextMatch')"
                  >
                    ›
                  </button>
                </div>
              </div>
            </div>
            <router-link to="/item" class="card-more">{{ $t('home.dashboard.itemManage') }}</router-link>
          </template>

          <!-- 愿望单 -->
          <template v-else-if="w.id === 'wish'">
            <div class="card-head">{{ $t('home.dashboard.wishlist') }}</div>
            <div class="card-scroll">
              <div v-if="wishes.length" class="wish-list">
                <div v-for="w in wishes.slice(0, nWish(w))" :key="w.id" class="wish-item" :class="{ done: w.status === 'ACHIEVED' }">
                  <span class="wish-dot" :class="w.status"></span><span class="wish-name">{{ w.title }}</span>
                </div>
              </div>
              <div v-else class="widget-empty">
                {{ $t('home.dashboard.noWish') }}
                <div class="widget-empty-hint">{{ $t('home.dashboard.wishHint') }}</div>
              </div>
            </div>
            <router-link to="/wish" class="card-more">{{ $t('home.dashboard.viewAll') }}</router-link>
          </template>

          <!-- 资产与账本使用同日快照，缺数据时不把贷款当作零 -->
          <template v-else-if="w.id === 'asset'">
            <div class="card-head">{{ $t('home.dashboard.asset') }}</div>
            <div v-if="assetCard" class="asset-body">
              <div class="asset-net">
                <span class="asset-net-label">{{ $t('home.dashboard.assetNet') }}</span>
                <span class="asset-net-val" :title="$t('home.dashboard.assetNote')">¥{{ formatYuan(assetCard.net) }}</span>
              </div>
              <div v-if="tierOf(w) !== 'S'" class="asset-breakdown">
                <div class="asset-row">
                  <span>{{ $t('home.dashboard.assetFund') }}</span
                  ><span>¥{{ formatYuan(assetCard.fund) }}</span>
                </div>
                <div class="asset-row">
                  <span>{{ $t('home.dashboard.assetInvest') }}</span
                  ><span>¥{{ formatYuan(assetCard.invest) }}</span>
                </div>
                <div class="asset-row">
                  <span>{{ $t('home.dashboard.assetDebt') }}</span>
                  <span>−¥{{ formatYuan(assetCard.debt) }}</span>
                </div>
              </div>
            </div>
            <div v-else-if="assetError" class="asset-note">{{ $t(assetError) }}</div>
            <router-link to="/book?tab=ledger" class="card-more">{{ $t('home.dashboard.assetDetail') }}</router-link>
          </template>

          <!-- 健康(V12.89):本人最近 7 天睡眠与今日活动;空态引导去设置里配同步 -->
          <template v-else-if="w.id === 'health'">
            <div class="card-head">{{ $t('home.dashboard.health') }}</div>
            <div v-if="healthSummary && healthSummary.hasData" class="health-body">
              <div class="health-top">
                <div class="health-sleep">
                  <span class="health-sleep-val">{{ sleepText($t, healthSleepRow?.sleepMin) }}</span>
                  <span class="health-sleep-label">{{ $t('health.metrics.sleep') }}</span>
                </div>
                <svg class="health-spark" viewBox="0 0 140 32" preserveAspectRatio="none" aria-hidden="true">
                  <rect v-for="b in healthBars" :key="b.key" :x="b.x" :y="b.y" width="12" :height="b.h" rx="2" />
                </svg>
              </div>
              <div class="health-row">
                <span>{{ $t('health.metrics.steps') }}</span>
                <span class="health-row-val">{{ formatMetric('STEPS', healthToday?.steps) }}</span>
              </div>
              <div class="health-row">
                <span>{{ $t('health.metrics.restingHr') }}</span>
                <span class="health-row-val">{{ formatMetric('RESTING_HR', healthToday?.restingHr) }}</span>
              </div>
            </div>
            <div v-else class="widget-empty">
              {{ $t('home.dashboard.healthEmpty') }}
              <div class="widget-empty-hint">{{ $t('home.dashboard.healthHint') }}</div>
            </div>
            <router-link to="/health" class="card-more">{{ $t('home.dashboard.healthDetail') }}</router-link>
          </template>

          <!-- 本月收支 + 理财持仓(本金不计收支,单独一行,点了直达理财页签) -->
          <template v-else-if="w.id === 'finance'">
            <div class="card-head">{{ $t('home.dashboard.finance') }}</div>
            <div class="finance-body">
              <div class="fin-item">
                <span class="fin-label">{{ $t('home.dashboard.income') }}</span
                ><span class="fin-val income">+{{ bookSummary?.income || 0 }}</span>
              </div>
              <div class="fin-item">
                <span class="fin-label">{{ $t('home.dashboard.expense') }}</span
                ><span class="fin-val expense">-{{ bookSummary?.expense || 0 }}</span>
              </div>
              <div class="fin-item">
                <span class="fin-label">{{ $t('home.dashboard.balance') }}</span
                ><span class="fin-val" :class="(bookSummary?.balance || 0) >= 0 ? 'income' : 'expense'">{{
                  bookSummary?.balance || 0
                }}</span>
              </div>
            </div>
            <!-- 没有持仓时整行不渲染,不占位、不显示 0 -->
            <router-link v-if="financeHolding.count" to="/book?tab=finance" class="fin-holding">
              <span class="fin-holding-label">{{ $t('home.dashboard.financeHolding') }}</span>
              <span class="fin-holding-val">¥{{ formatYuan(financeHolding.principal, 0) }}</span>
              <span class="fin-holding-count">{{ $t('home.dashboard.financeHoldingCount', { n: financeHolding.count }) }}</span>
            </router-link>
            <router-link to="/book" class="card-more">{{ $t('home.dashboard.viewDetail') }}</router-link>
          </template>

          <!-- 每日一图 / 每日知识 -->
          <template v-else-if="w.id === 'daily'">
            <div class="card-head">
              {{ dailyImageOn ? $t('daily.image') : $t('daily.knowledge')
              }}<button v-if="dailyKnowledgeOn" class="daily-next" :title="$t('daily.next')" @click.stop="reloadDaily()">↻</button>
            </div>
            <div class="card-scroll daily-scroll">
              <div v-if="dailyImage" class="daily-pic">
                <img :src="dailyImage.url" :alt="dailyImage.copyright || ''" loading="lazy" />
                <span v-if="dailyImage.copyright" class="daily-cap">{{ dailyImage.copyright }}</span>
              </div>
              <div v-if="dailyKnowledge" class="daily-know">{{ dailyKnowledge }}</div>
              <div v-if="!dailyImage && !dailyKnowledge" class="empty-hint">{{ dailyEmptyHint }}</div>
            </div>
          </template>

          <!-- 拍立得 -->
          <template v-else-if="w.id === 'album'">
            <div class="album-container" :style="{ '--polaroid-w': polaroidW(w) + 'px' }">
              <div v-if="recentPhotos.length" class="polaroid-stack">
                <div
                  v-for="(p, i) in recentPhotos"
                  :key="p.id"
                  class="polaroid-pos"
                  :style="{
                    transform: `rotate(${polaroidLayout[i]?.rotate || 0}deg) translate(${polaroidLayout[i]?.dx || 0}px, ${polaroidLayout[i]?.dy || 0}px)`,
                    zIndex: polaroidLayout[i]?.z || 1,
                  }"
                >
                  <div class="polaroid" v-a11y-click @click="!editMode && openViewer(i)">
                    <img :src="p.url" :alt="p.description || ''" />
                    <div v-if="p.description" class="polaroid-caption">{{ p.description }}</div>
                  </div>
                </div>
              </div>
              <div
                v-else
                class="album-closed"
                v-a11y-click
                :style="{ width: albumCoverW(w) + 'px' }"
                @click="!editMode && $router.push('/album')"
              >
                <div class="album-book" :class="{ open: albumOpen }">
                  <div class="album-page">
                    <Transition name="album-page">
                      <div v-if="historyPhotos.length" :key="albumIdx" class="album-page-card">
                        <img :src="historyPhotos[albumIdx]?.url" :alt="historyPhotos[albumIdx]?.description || ''" class="album-page-img" />
                        <div class="album-page-back"></div>
                      </div>
                      <div v-else key="empty" class="album-page-img album-page-empty">
                        <span>{{ $t('home.dashboard.addPhoto') }}</span>
                      </div>
                    </Transition>
                  </div>
                  <div class="album-cover">
                    <div class="album-cover-front">
                      <img :src="albumCoverUrl" :alt="$t('home.dashboard.album')" class="album-cover-img" />
                    </div>
                    <div class="album-cover-back"></div>
                  </div>
                </div>
              </div>
            </div>
          </template>
        </div>
      </div>
    </template>

    <!-- 右下角加号:添加「每日一图/每日知识」卡片(已在首页时不显示) -->
    <button v-if="!hasDaily" class="daily-add-fab" :title="$t('daily.add')" @click="addDaily">+</button>

    <!-- 拖拽幽灵(从侧边栏拖出组件时) -->
    <div v-if="ghostActive" class="drag-ghost" :class="{ 'ghost-grown': ghostGrown }" :style="{ left: ghostX + 'px', top: ghostY + 'px' }">
      <span class="ghost-label">{{ ghostLabel }}</span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, defineAsyncComponent, onMounted, onBeforeUnmount, onUnmounted, inject, nextTick, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useAppStore } from '@/stores/app'
import { useI18n } from 'vue-i18n'
import { taskApi, pointsApi, planApi, bookApi, financeApi, wishApi, itemApi, kitchenApi, healthApi } from '@/api'
import { useWeatherBg } from '@/composables/useWeatherBg'
import { useDaily } from '@/composables/useDaily'
import { usePullRefresh } from '@/composables/usePullRefresh'
import { syncLoanRepays, useNetWorth } from '@/composables/useLoanRepays'
import { buildAgenda } from '@/utils/agenda'
import { gsap } from 'gsap'
import { ElMessage } from 'element-plus'
import { Search, Microphone } from '@element-plus/icons-vue'
import PhotoViewer from '@/components/PhotoViewer.vue'
import ElderHome from '@/components/ElderHome.vue'
import FamilyCoverBanner from '@/components/FamilyCoverBanner.vue'
import { useDisplayMode } from '@/composables/useDisplayMode'
import albumCoverUrl from '@/assets/album-cover.jpg'
const FloorPlanCanvas = defineAsyncComponent(() => import('@/views/item/FloorPlanCanvas.vue'))
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { compactDashboard, dashboardOrder } from '@/utils/adaptiveLayout'
import { useWidgetDrag } from '@/utils/useWidgetDrag'
import { feedPath, feedTypeLabel as feedTypeLabelOf, feedSummary as feedSummaryOf } from '@/utils/feed'
import { useHomeFeed } from '@/composables/useHomeFeed'
import { formatYuan } from '@/utils/money'
import { sleepText, formatMetric } from '@/utils/healthMetrics'
import { summarizePortfolio } from '@/utils/finance'
import { formatRelativeTime } from '@/utils/datetime'
import { pickDefaultFloor } from '@/utils/floorPlanGeom'
import { canSeePlan, compactPlace, sameId } from '@/utils/itemLookup'
import { useHomeItemSearch } from '@/composables/useHomeItemSearch'
import { dictText } from '@/utils/dict'
import { showCoverBanner } from '@/utils/shareLanding'
import { syncPref, writePref } from '@/utils/userPref'

const router = useRouter()
const userStore = useUserStore()
const appStore = useAppStore()
const { t } = useI18n()
const sunLight = inject(SUN_LIGHT_KEY)
const { isElder } = useDisplayMode()
const root = ref(null)
let ctx

const editMode = computed(() => appStore.homeEditMode)
const finishEdit = () => {
  appStore.toggleHomeEditMode()
}
// 进入编辑模式清除入场动画残留:GSAP from 的中间态 transform 在 tween 被中断(DOM 重建等)后会永久
// 残留在组件上,使组件偏离基础位置;编辑态语义是精确对齐,进场先 kill 动画并清掉非 Vue 管理的 inline 样式。
watch(editMode, (on) => {
  if (!on) return
  gsap.killTweensOf('.dash-card')
  gsap.set('.dash-card', { clearProps: 'transform,opacity,visibility' })
})

// ========== 画布尺寸:自适应屏幕分辨率(自由布局,无栅格吸附) ==========
// COLS/ROWS 仅作「等效栅格」参考:用于四档面积推导、天气主角放大、拖入默认尺寸折算
const COLS = 12
const ROWS = 9
// 折叠以及不同主题的侧栏宽度都由外壳决定，画布跟随主区的真实边界。
const bounds = ref({ left: 0, width: 0 })
const winH = ref(window.innerHeight)
const measureCanvas = () => {
  const box = root.value?.getBoundingClientRect()
  if (!box) return
  if (bounds.value.left !== box.left || bounds.value.width !== box.width) bounds.value = { left: box.left, width: box.width }
  winH.value = window.innerHeight
}
let canvasObserver
onMounted(() => {
  measureCanvas()
  if (window.ResizeObserver && root.value) {
    canvasObserver = new ResizeObserver(measureCanvas)
    canvasObserver.observe(root.value)
  }
  window.addEventListener('resize', measureCanvas)
})
onUnmounted(() => {
  canvasObserver?.disconnect()
  window.removeEventListener('resize', measureCanvas)
})
const compact = computed(() => compactDashboard(bounds.value.width, winH.value))
const MARGIN = {
  top: 32,
  right: 40,
  bottom: 40,
  get left() {
    return bounds.value.left + 40
  },
}

// 自由布局画布:组件以画布内的比例坐标 x/y/w/h(0~1)存储,渲染时换算成 px,窗口缩放等比例自适应。
// x/y 为左上角相对画布左上角的比例,w/h 为相对画布宽高的比例。
const canvasW = computed(() => Math.max(1, bounds.value.width - 40 - MARGIN.right))
// 分享落地的封面门脸:只在看别人家的分享链接时出现,自己家不挂(见 utils/shareLanding)
const showDoorSign = computed(() => showCoverBanner(family.value, userStore.userInfo?.familyId))
// 低矮横条:按画布宽度取比例并夹在 96~150px,占一条「门牌」的高度,不挤掉卡片区
const doorSignH = computed(() => (showDoorSign.value ? Math.round(Math.min(150, Math.max(96, canvasW.value * 0.11))) : 0))
// 横幅与卡片共用画布坐标系:卡片是 fixed 定位,横幅同样 fixed 贴在画布左上角
const doorSignStyle = computed(() =>
  compact.value ? { height: doorSignH.value + 'px' } : { left: MARGIN.left + 'px', top: MARGIN.top + 'px', width: canvasW.value + 'px' },
)
const canvasH = computed(() => Math.max(0, winH.value - MARGIN.top - MARGIN.bottom - doorSignH.value))

const compactHeight = (w) => ({ S: 196, M: 244, L: 284, XL: 324 })[displayTier(w)]
const cardStyle = (w) => {
  if (compact.value) return { height: compactHeight(w) + 'px' }
  const s = {
    left: MARGIN.left + w.x * canvasW.value + 'px',
    top: MARGIN.top + doorSignH.value + w.y * canvasH.value + 'px',
    width: w.w * canvasW.value + 'px',
    height: w.h * canvasH.value + 'px',
  }
  if (w._z) s.zIndex = w._z
  return s
}

// 相册内容尺寸:按组件实际像素的宽高双向预算取 min——宽页面(列宽远大于行高)时受高度约束,
// 不再随组件宽度撑大;cardStyle 同源的画布比例数学
const albumBox = (w) => ({
  W: compact.value ? (bounds.value.width < 630 ? bounds.value.width - 32 : (bounds.value.width - 48) / 2) : w.w * canvasW.value,
  H: compact.value ? compactHeight(w) : w.h * canvasH.value,
})
// 拍立得宽:全高≈0.75P+22(4:3 图+白框+手写条),高向不超组件高 55%,宽向不超组件宽 42%
const polaroidW = (w) => {
  const { W, H } = albumBox(w)
  return Math.round(Math.max(80, Math.min(W * 0.42, (H * 0.55 - 22) / 0.75, 170)))
}
// 相册封面宽:4:3 → 全高=宽×0.75,宽取组件宽 70% 与组件高 95% 的较小者
const albumCoverW = (w) => {
  const { W, H } = albumBox(w)
  return Math.round(Math.min(W * 0.7, H * 0.95))
}

// ========== 数据 ==========
const family = computed(() => appStore.family)
const feeds = ref([])
const tasks = ref([])
const allPhotos = computed(() => appStore.photos)
const weather = computed(() => sunLight?.weather.value)
const weatherDetail = computed(() => sunLight?.weatherDetail?.value)
const todayHigh = computed(() => weatherDetail.value?.daily?.[0]?.tempMax ?? null)
const todayLow = computed(() => weatherDetail.value?.daily?.[0]?.tempMin ?? null)
const anniversaries = computed(() => appStore.stats.upcomingEvents || [])
// 亲友圈分享来的纪念日:首页角标标明来源,写侧仍在所属家庭
const sharedFromText = (s) => t('audience.sharedFrom', { name: s.alias || s.familyName || '' })
const pointsStats = ref({})
const reminders = ref([])
const bookSummary = ref(null)
// 理财持仓概览(本金 / 持有笔数):与本月收支同卡展示,本金不进收支所以单独一行
const financeList = ref([])
const financeHolding = computed(() => {
  const s = summarizePortfolio(financeList.value)
  return { principal: s.holdingPrincipal, count: s.holdingCount }
})
const { assetCard, assetError, loadAssets, clearAssets } = useNetWorth()
const wishes = ref([])
const {
  itemKeyword,
  rows: searchResults,
  source: searchSource,
  searched,
  searching: aiSearching,
  search: searchItems,
  failure: itemFindError,
  openItemResult,
  clearItemSearch,
} = useHomeItemSearch(
  () => itemHouseId.value,
  (idx) => focusMatch(idx),
)
const todayRecipes = ref([])

const loadPoints = async () => {
  if (userStore.isLoggedIn) {
    try {
      pointsStats.value = await pointsApi.stats()
    } catch (e) {}
  }
}
const loadReminders = async () => {
  // 今日卡 = 今天的计划 + 今天的提醒(与家庭计划页同源,口径由后端 /plan/today 决定)
  if (userStore.isLoggedIn) {
    try {
      reminders.value = buildAgenda(await planApi.today())
    } catch (e) {}
  }
}
const loadBookSummary = async () => {
  // 收支/理财卡只对账本可读的成员取数(后端 /book/summary 对 NONE 也给空摘要,前端先省掉两个请求)
  if (userStore.isLoggedIn && userStore.canReadBook) {
    // 本月收支与理财持仓互不依赖,并行取;理财接口失败不影响收支卡
    const [summary, list] = await Promise.all([bookApi.summary().catch(() => null), financeApi.list().catch(() => [])])
    if (summary) bookSummary.value = summary
    financeList.value = Array.isArray(list) ? list : []
  }
}
const loadWishes = async () => {
  // 愿望列表对游客开放(后端返回演示家庭的公开愿望),故不限定登录态
  try {
    wishes.value = await wishApi.list()
  } catch (e) {}
}
// 健康卡:只取本人最近 7 天摘要(后端 /health/summary 只回本人,他人数据走 /health 页);游客不发请求
const healthSummary = ref(null)
const healthToday = computed(() => {
  const items = healthSummary.value?.items
  return Array.isArray(items) && items.length ? items[items.length - 1] : null
})
// 睡眠按「入睡日」落库(昨晚那一觉记在昨天那行),卡上要取最近一条有睡眠的记录,
// 否则每天上午打开首页睡眠都是「—」,而步数/心率是当天的
const healthSleepRow = computed(() => {
  const items = healthSummary.value?.items
  if (!Array.isArray(items)) return null
  for (let i = items.length - 1; i >= 0; i--) if (items[i].sleepMin != null) return items[i]
  return null
})
// 7 天睡眠微条形图:viewBox 140×32,7 根 12 宽、间距 20;缺数据留 2px 底座示意「那天没记录」
const healthBars = computed(() => {
  const items = healthSummary.value?.items || []
  const max = Math.max(1, ...items.map((d) => d.sleepMin || 0))
  return items.map((d, i) => {
    const h = d.sleepMin ? Math.max(3, Math.round((d.sleepMin / max) * 28)) : 2
    return { key: `${d.date}-${i}`, x: i * 20 + 2, y: 30 - h, h }
  })
})
const loadHealth = async () => {
  if (!userStore.isLoggedIn) return
  try {
    healthSummary.value = await healthApi.summary(7)
  } catch (e) {}
}

const loadTodayRecipes = async () => {
  // 菜谱对游客开放(后端未登录时按演示家庭取数),故不限定登录态
  try {
    const data = await kitchenApi.menu()
    todayRecipes.value = data?.todayRecommend || []
  } catch (e) {}
}
const doCheckin = async () => {
  try {
    const r = await pointsApi.checkin()
    ElMessage.success(t('home.dashboard.checkinToast', { points: r.points, streak: r.streak }))
    await loadPoints()
  } catch (e) {}
}

const SEVEN_DAYS = 7 * 86400000
// 近7天照片与拍立得抽样:ref + watch 一次性生成(computed 内禁 Date.now()/Math.random(),
// 否则任何重算都会重新洗牌导致拍立得随机跳动 —— 见 AGENTS.md computed 纯函数规范)
const sevenDayPhotos = ref([])
const viewerVisible = ref(false)
const viewerIdx = ref(0)
const recentPhotos = ref([])
// 历史照片(全部照片打乱):供相册封面翻开后随机轮播,computed 内禁 Math.random 故放 watch 一次性生成
const historyPhotos = ref([])
watch(
  allPhotos,
  (photos) => {
    const now = Date.now()
    const ps = photos.filter((p) => p.createdAt && now - new Date(p.createdAt).getTime() < SEVEN_DAYS)
    sevenDayPhotos.value = ps
    const shuffled = ps.slice()
    for (let i = shuffled.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1))
      ;[shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]]
    }
    recentPhotos.value = shuffled.slice(0, 7)
    const hist = photos.slice()
    for (let i = hist.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1))
      ;[hist[i], hist[j]] = [hist[j], hist[i]]
    }
    historyPhotos.value = hist
  },
  { immediate: true },
)
const polaroidLayout = ref([])
watch(
  recentPhotos,
  (ps) => {
    polaroidLayout.value = ps.map((p, i) => ({
      rotate: (Math.random() - 0.5) * 50,
      dx: (Math.random() - 0.5) * 340,
      dy: (Math.random() - 0.5) * 140,
      z: i + 1,
    }))
  },
  { immediate: true },
)
// 点击拍立得 → 打开照片大图(重新设计以前的交互)
const openViewer = (idx) => {
  const all = sevenDayPhotos.value
  const clicked = recentPhotos.value[idx]
  const realIdx = clicked ? all.findIndex((p) => p.id === clicked.id) : 0
  viewerIdx.value = realIdx < 0 ? 0 : realIdx
  viewerVisible.value = true
}

// ========== 相册封面翻开:随机历史照片轮播(静躺 2s → 翻开 1.5s) ==========
const albumOpen = ref(false)
const albumIdx = ref(0)
let albumTimer = null
// 每张照片节奏 = 静躺 2000ms + 翻阅 1500ms;1500ms 与 CSS .album-page-card transform 1.5s / .album-page-img,back opacity 1.5s 一致
const ALBUM_PAGE_MS = 3500
const onAlbumEnter = () => {
  if (!HOVER_CAPABLE) return
  if (recentPhotos.value.length > 0 || !historyPhotos.value.length) return // 有近期照片时走拍立得分支,无历史照片无轮播
  albumOpen.value = true
  albumIdx.value = 0
  if (albumTimer) clearInterval(albumTimer)
  if (historyPhotos.value.length > 1)
    albumTimer = setInterval(() => {
      albumIdx.value = (albumIdx.value + 1) % historyPhotos.value.length
    }, ALBUM_PAGE_MS)
}
const onAlbumLeave = () => {
  albumOpen.value = false
  if (albumTimer) {
    clearInterval(albumTimer)
    albumTimer = null
  }
  albumIdx.value = 0
}

// 动态类型标签/摘要走共享 utils/feed.js;相对时间走 utils/datetime.js(与移动端首页、暖居首页同口径)
const feedTypeLabel = (type) => feedTypeLabelOf(t, type)
const feedSummary = (f) => feedSummaryOf(t, f)
const formatTime = (d) => formatRelativeTime(t, d)
const goFeed = (f) => {
  const path = feedPath(f)
  if (path) router.push(path)
}
const rewardIcon = (type) => ({ POINTS: '🎁', ITEM: '📦' })[type] || '⭕'
const taskStatusLabel = (s) => dictText(t, 'taskStatus', s)
const weatherText = computed(() => weather.value?.text || '')

const { scope, fetchFeed } = useHomeFeed()
const loadFeedAndTasks = async () => {
  const current = scope.value
  const feedPromise = fetchFeed()
    .then((r) => {
      if (current === scope.value) feeds.value = r || []
    })
    .catch(() => {})
  const taskPromise = userStore.isLoggedIn
    ? taskApi
        .list()
        .then((r) => {
          if (current === scope.value) tasks.value = (Array.isArray(r) ? r : r.records || []).filter((t) => t.status !== 'CANCELLED')
        })
        .catch(() => {})
    : Promise.resolve()
  await Promise.all([feedPromise, taskPromise])
}
watch(scope, () => {
  feeds.value = []
  tasks.value = []
  loadFeedAndTasks()
})

// ========== 布局状态 ==========
// 默认布局沿用原排版(12 列 × 9 行视觉),再折算成画布比例坐标 x/y/w/h(0~1)
const DEFAULT_LAYOUT = [
  { id: 'feed', col: 0, row: 0, w: 4, h: 5 },
  { id: 'weather', col: 4, row: 0, w: 3, h: 3 },
  { id: 'anni', col: 7, row: 0, w: 3, h: 3 },
  { id: 'today', col: 4, row: 3, w: 3, h: 2 },
  { id: 'album', col: 0, row: 5, w: 4, h: 4 },
  { id: 'search', col: 4, row: 5, w: 4, h: 5 },
  { id: 'recipe', col: 8, row: 3, w: 2, h: 2 },
  { id: 'wish', col: 10, row: 3, w: 2, h: 2 },
  { id: 'finance', col: 8, row: 5, w: 2, h: 2 },
  // 资产卡:只进默认布局(新用户/恢复默认),已有用户的 localStorage 布局不强插
  { id: 'asset', col: 10, row: 5, w: 2, h: 2 },
  // 健康卡(V12.89):排在资产之后;只进默认布局,已有用户可从侧栏拖入
  { id: 'health', col: 10, row: 7, w: 2, h: 2 },
].map((g) => ({ id: g.id, x: g.col / COLS, y: g.row / ROWS, w: g.w / COLS, h: g.h / ROWS }))

// 布局键加版本号:v3 起组件改为自由布局(x/y/w/h 画布比例),旧 v1/v2 栅格布局语义不兼容,直接丢弃
const STORAGE_KEY = 'ihomy:dashboard:layout:v3'
// 账号同步键(服务端 sys_user_pref.pref_key):布局跟人走,换设备登录即恢复;版本号同样写在键里
const PREF_KEY = 'home.layout.v3'

// 拖入/拖出默认尺寸(排版方案 §三「拖出默认尺寸」)
const WIDGET_DEFAULT_SIZE = {
  feed: { w: 4, h: 5 },
  album: { w: 5, h: 4 },
  search: { w: 4, h: 5 },
  weather: { w: 3, h: 3 },
  today: { w: 3, h: 3 },
  anni: { w: 3, h: 3 },
  recipe: { w: 2, h: 2 },
  wish: { w: 2, h: 2 },
  finance: { w: 2, h: 2 },
  asset: { w: 2, h: 2 },
  health: { w: 2, h: 2 },
  task: { w: 3, h: 3 },
  daily: { w: 2, h: 3 },
}

// 四档(排版方案 §二/§三):档位由等效栅格面积推导——画布比例 w/h × 列/行数 = 等效格宽/格高,
// 面积阈值与原栅格口径一致(小≤4、中≤9、大≤20、巨大>20)
function displayTier(w) {
  const area = w.w * COLS * (w.h * ROWS)
  if (area <= 4) return 'S'
  if (area <= 9) return 'M'
  if (area <= 20) return 'L'
  return 'XL'
}

// 卡片高度过小时隐藏标题行(原栅格 h===1 的语义,自由布局按实际像素判断)
const tinyCard = (w) => !compact.value && w.h * canvasH.value < 120

// 自由缩放最小尺寸(px):避免组件缩到不可见/不可操作
const MIN_W = 150
const MIN_H = 110

// 各组件四档内容条数(排版方案 §四):小/中/大/巨大 渐进展开,按组件实际尺寸档位决定
const nFeed = (w) => ({ S: 2, M: 4, L: 6, XL: 8 })[tierOf(w)] ?? 4
const nTask = (w) => ({ S: 2, M: 3, L: 5, XL: 50 })[tierOf(w)] ?? 3
const nReminder = (w) => ({ S: 0, M: 3, L: 6, XL: 50 })[tierOf(w)] ?? 3
const nAnni = (w) => ({ S: 1, M: 3, L: 5, XL: 50 })[tierOf(w)] ?? 3
const nRecipe = (w) => ({ S: 1, M: 2, L: 4, XL: 6 })[tierOf(w)] ?? 2
const nWish = (w) => ({ S: 2, M: 5, L: 8, XL: 50 })[tierOf(w)] ?? 5
// 热搜/今日待办/收支明细等大档才出现的功能
const showForecast = (w) => tierOf(w) === 'L' || tierOf(w) === 'XL'
// 预报天数:巨大档「未来三天」(不含今天,避免与顶部实况重复);大档「3 天」(含今天)
const forecastDays = (w) => {
  const daily = weatherDetail.value?.daily || []
  return tierOf(w) === 'XL' ? daily.slice(1, 4) : daily.slice(0, 3)
}
const fmtForecastDate = (d) => {
  const dt = new Date(d)
  return t('home.dashboard.dateFmt', { m: dt.getMonth() + 1, d: dt.getDate() })
}
// 巨大档关键指标(湿度/风力/PM2.5;缺数据显示 —)
const humidityText = computed(() => {
  const h = weatherDetail.value?.nowFull?.humidity
  return h != null ? `${h}%` : '—'
})
const windText = computed(() => {
  const f = weatherDetail.value?.nowFull
  if (!f) return '—'
  const dir = f.windDir || ''
  const scale = f.windScale != null ? t('home.dashboard.windScale', { n: f.windScale }) : ''
  return dir || scale ? `${dir} ${scale}`.trim() : '—'
})
const pm25Text = computed(() => {
  const p = weatherDetail.value?.air?.pm2p5
  return p != null ? `${p}` : '—'
})
const loadLayout = () => {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (raw) return JSON.parse(raw)
  } catch (e) {}
  return null
}
// 用户已经动过布局:此后不再用服务端下发的旧排版覆盖页面
const layoutTouched = ref(false)
// 落盘 = 本机缓存(刷新即读)+ 账号同步(登录后去抖上传,换设备能拿回自己的排版)
const saveLayout = () => {
  layoutTouched.value = true
  writePref(STORAGE_KEY, PREF_KEY, JSON.stringify(widgets.value.map((w) => ({ id: w.id, x: w.x, y: w.y, w: w.w, h: w.h }))))
}

const makeWidget = (cfg) => ({
  ...cfg,
  uid: cfg.id + '_' + Date.now() + '_' + Math.random().toString(36).slice(2, 6),
  _z: 0,
  _dragging: false,
})

const widgets = ref((loadLayout() || DEFAULT_LAYOUT).map(makeWidget))

// 进页面与服务端对齐一次:账号里有布局就以它为准(换设备即恢复);
// 账号里还没有而本机有,则由 syncPref 把本机这份交上去。正在编辑时不覆盖。
const applyRemoteLayout = async () => {
  const raw = await syncPref(STORAGE_KEY, PREF_KEY)
  if (!raw || layoutTouched.value || editMode.value) return
  try {
    const arr = JSON.parse(raw)
    if (Array.isArray(arr) && arr.length) widgets.value = arr.map(makeWidget)
  } catch (e) {}
}

const displayedWidgets = computed(() => (compact.value ? dashboardOrder(visibleWidgets.value) : visibleWidgets.value))
const visibleWidgets = computed(() =>
  widgets.value.filter((w) => {
    if (['today', 'task', 'search'].includes(w.id)) return userStore.isLoggedIn
    // 收支/资产卡跟账本可见性同口径:被家长设为「不可见」的成员连卡都不渲染
    if (['finance', 'asset'].includes(w.id)) return userStore.isLoggedIn && userStore.canReadBook
    // 健康卡只给本人看:游客不渲染(计划 §8.3)
    if (w.id === 'health') return userStore.isLoggedIn
    if (w.id === 'anni') return anniversaries.value.length > 0
    // 愿望单对游客开放(后端返回演示家庭的公开愿望);无数据时不展示,避免留一张空卡
    if (w.id === 'wish') return wishes.value.length > 0
    // 今日推荐同样对游客开放(后端未登录时按演示家庭取数);无菜谱时不展示
    if (w.id === 'recipe') return todayRecipes.value.length > 0
    return true
  }),
)

const resetLayout = () => {
  widgets.value = DEFAULT_LAYOUT.map(makeWidget)
  saveLayout()
  ElMessage.success(t('warm.layoutReset'))
}

// 资产卡在布局里、已登录且账本可读时才取数(拖入/恢复默认/登录完成都会触发);游客不发请求,卡片本身也不渲染
const hasAsset = computed(() => widgets.value.some((w) => w.id === 'asset'))
watch(
  [hasAsset, () => userStore.isLoggedIn, () => userStore.canReadBook, () => userStore.userInfo?.familyId, () => userStore.userInfo?.id],
  async ([on, loggedIn, readable], _, onCleanup) => {
    clearAssets()
    if (!on || !loggedIn || !readable) return
    let active = true
    onCleanup(() => {
      active = false
    })
    const result = await syncLoanRepays().catch(() => null)
    if (!active) return
    if (result?.created || result?.moved || result?.adjusted) loadBookSummary()
    loadAssets()
  },
  { immediate: true },
)

// 健康卡同上:拖入/默认布局/登录完成触发拉一次摘要
const hasHealth = computed(() => widgets.value.some((w) => w.id === 'health'))
watch(
  [hasHealth, () => userStore.isLoggedIn],
  ([on, loggedIn]) => {
    if (on && loggedIn) loadHealth()
  },
  { immediate: true },
)

// ========== 每日一图 / 每日知识(公开卡片,右下角加号加入;偏好读设置页 ihomy-daily) ==========
const {
  image: dailyImage,
  knowledge: dailyKnowledge,
  imageOn: dailyImageOn,
  knowledgeOn: dailyKnowledgeOn,
  load: loadDaily,
  reload: reloadDaily,
} = useDaily()
const dailyEmptyHint = computed(() => (dailyImageOn || dailyKnowledgeOn ? t('daily.loading') : t('daily.off')))
const hasDaily = computed(() => widgets.value.some((w) => w.id === 'daily'))
const addDaily = () => {
  if (hasDaily.value) return
  const size = WIDGET_DEFAULT_SIZE.daily
  const wf = size.w / COLS
  const hf = size.h / ROWS
  widgets.value.push(makeWidget({ id: 'daily', x: 1 - wf, y: 1 - hf, w: wf, h: hf }))
  saveLayout()
  ElMessage.success(t('warm.addedToast', { label: widgetLabel('daily') }))
}
watch(
  hasDaily,
  (on) => {
    if (on) loadDaily()
  },
  { immediate: true },
)

const removeWidget = (w) => {
  widgets.value = widgets.value.filter((x) => x.uid !== w.uid)
  saveLayout()
}

// 相册封面翻开依赖:仅「支持 hover + 精确指针」设备参与翻页(触摸设备 tap 会误触)
const HOVER_CAPABLE =
  typeof window !== 'undefined' &&
  !!window.matchMedia &&
  window.matchMedia('(hover: hover)').matches &&
  window.matchMedia('(pointer: fine)').matches

// 生效档位:仅按组件实际尺寸推导(hover 放大/推开邻居逻辑已移除,见 docs/光尘首页hover放大逻辑备份.md)
const tierOf = (w) => displayTier(w)

const onCardEnter = (w) => {
  if (w.id === 'album') onAlbumEnter()
}
const onCardLeave = () => {
  onAlbumLeave()
}

// ========== P3 天气 AI 生图背景(排版方案 §4.4) ==========
// 生成/缓存/落库/无图兜底统一走 useWeatherBg(与暖居外壳 WarmLayout 同源,同一缓存键,家庭内去重)
const { weatherBg, load: loadWeatherBg } = useWeatherBg()
watch(
  [() => weather.value?.city, () => weather.value?.text, () => weather.value?.iconCode],
  () => {
    if (weather.value) loadWeatherBg(weather.value)
  },
  { immediate: true },
)

// ========== P3 找物语音输入(浏览器 Web Speech API,无需后端 ASR 模型) ==========
const voiceListening = ref(false)
let voiceRecog = null
const startVoice = () => {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SR) {
    ElMessage.info(t('home.dashboard.voiceUnsupported'))
    return
  }
  try {
    voiceRecog = new SR()
    voiceRecog.lang = 'zh-CN'
    voiceRecog.interimResults = false
    voiceRecog.maxAlternatives = 1
    voiceRecog.onresult = (e) => {
      const txt = (e.results?.[0]?.[0]?.transcript || '').trim()
      if (txt) {
        itemKeyword.value = txt
        searchItems()
      }
    }
    voiceRecog.onend = () => {
      voiceListening.value = false
    }
    voiceRecog.onerror = () => {
      voiceListening.value = false
      ElMessage.error(t('home.dashboard.voiceFailed'))
    }
    voiceRecog.start()
    voiceListening.value = true
  } catch (e) {
    voiceListening.value = false
  }
}
const stopVoice = () => {
  if (voiceRecog) {
    try {
      voiceRecog.stop()
    } catch {}
  }
  voiceListening.value = false
}
const toggleVoice = () => {
  voiceListening.value ? stopVoice() : startVoice()
}
onBeforeUnmount(() => {
  if (voiceRecog) {
    try {
      voiceRecog.abort()
    } catch {}
  }
})

// ========== P3 找物组件户型图(排版方案 §4.3,只读) ==========
const itemHouses = ref([])
const itemHouseId = ref(null)
const itemFloor = ref(1)
const homeFloorPlan = ref({ rooms: [], furnitures: [], items: [], imageUrl: null, scale: 100 })
const fpFitKey = ref(0)
const floorPlanOpacity = ref(1)
const floorPlanImg = ref({ x: 0, y: 0, k: 1 })
// 底图不透明度/变换(平移缩放)存于楼层配置 houses[i].floorPlans[floor] 内,
// 与物品定位页 floorPlanOpacity/floorPlanImg 口径一致——首页预览必须同样应用,否则底图按 k=1 自然比例渲染,与户型图错位。
const applyFloorConfig = () => {
  const house = itemHouses.value.find((h) => sameId(h.id, itemHouseId.value))
  let opacity = 1
  let img = { x: 0, y: 0, k: 1 }
  if (house && house.floorPlans) {
    try {
      const cfg = JSON.parse(house.floorPlans)[itemFloor.value]
      opacity = cfg?.imageVisible === false ? 0 : (cfg?.opacity ?? 1)
      if (cfg?.img) img = { ...cfg.img }
    } catch {}
  }
  floorPlanOpacity.value = opacity
  floorPlanImg.value = img
}
const fpHighlight = computed(() => (currentMatch.value && canSeePlan(currentMatch.value) ? [currentMatch.value.id] : []))
const hasFloorPlan = computed(() => homeFloorPlan.value.rooms.length || homeFloorPlan.value.imageUrl || homeFloorPlan.value.items.length)
// 命中导航:上/下一个 + 放大居中(与 item 页 focusItem 同款:切到命中房子/楼层 → 重载户型图 → 聚焦)
const matchIdx = ref(0)
const fpCanvasRef = ref(null)
const currentMatch = computed(() => searchResults.value[matchIdx.value] || null)
const focusMatch = async (idx, refresh = false) => {
  const it = searchResults.value[idx]
  if (!it) return
  matchIdx.value = idx
  if (!canSeePlan(it)) return
  const house = itemHouses.value.find((h) => sameId(h.id, it.house_id))
  if (!house) return
  if (
    refresh ||
    !sameId(house.id, itemHouseId.value) ||
    Number(it.floor) !== itemFloor.value ||
    !hasFloorPlan.value ||
    (it.plan_version != null && !sameId(it.plan_version, homeFloorPlan.value.planVersion))
  ) {
    itemHouseId.value = house.id
    itemFloor.value = Number(it.floor)
    await loadFloorPlanPreview()
  }
  await nextTick()
  const canvas = Array.isArray(fpCanvasRef.value) ? fpCanvasRef.value[0] : fpCanvasRef.value
  if (currentMatch.value === it) canvas?.focusItem(it.id)
}
const prevMatch = () => {
  if (matchIdx.value > 0) focusMatch(matchIdx.value - 1)
}
const nextMatch = () => {
  if (matchIdx.value < searchResults.value.length - 1) focusMatch(matchIdx.value + 1)
}
// 与 item 页 defaultFloorOf 口径一致:默认楼层 = floorPlans 键 ∪ 该房房间楼层;
// 有 1 楼选 1 楼,无 1 楼选最高层。硬编码 floor=1 会在无 1 楼(如 -1/3/15)的房子上拉到空户型图。
const defaultFloorOfPreview = async (house) => {
  const extra = []
  try {
    const houseRooms = await itemApi.rooms(house.id)
    ;(houseRooms || []).forEach((r) => extra.push(r.floor))
  } catch {}
  return pickDefaultFloor(house?.floorPlans, extra)
}
const loadItemHouses = async () => {
  if (!userStore.isLoggedIn) return
  try {
    const ticket = ++homeSequence
    const list = (await itemApi.houses()) || []
    if (ticket !== homeSequence || !userStore.isLoggedIn) return
    itemHouses.value = list
    if (!itemHouses.value.some((h) => sameId(h.id, itemHouseId.value))) {
      itemHouseId.value = null
      clearHomePlan()
    }
    if (currentMatch.value && canSeePlan(currentMatch.value)) {
      await focusMatch(matchIdx.value, true)
    } else if (itemHouses.value.length && !itemHouseId.value) {
      const house = itemHouses.value[0]
      itemHouseId.value = house.id
      const suggested = await defaultFloorOfPreview(house)
      if (!sameId(house.id, itemHouseId.value) || currentMatch.value) return
      itemFloor.value = suggested
      await loadFloorPlanPreview()
    } else if (itemHouseId.value) {
      await loadFloorPlanPreview()
    }
  } catch (e) {}
}
let previewSequence = 0,
  homeSequence = 0
const clearHomePlan = () => {
  homeFloorPlan.value = { items: [], rooms: [], furnitures: [], imageUrl: null, scale: 100 }
}
watch(
  () => [userStore.isLoggedIn, userStore.userInfo?.familyId, userStore.userInfo?.id, userStore.userInfo?.role].join('/'),
  () => {
    ++previewSequence
    ++homeSequence
    itemHouseId.value = null
    itemHouses.value = []
    clearHomePlan()
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  ++previewSequence
  ++homeSequence
})
const loadFloorPlanPreview = async () => {
  const request = ++previewSequence
  clearHomePlan()
  if (!itemHouseId.value) return
  applyFloorConfig()
  try {
    const data = await itemApi.floorPlan(itemHouseId.value, itemFloor.value)
    if (request !== previewSequence) return
    homeFloorPlan.value = data
    fpFitKey.value++
  } catch (e) {}
}

// ========== 拖拽 + 缩放(自由布局,正常模式即可直接调整) ==========
let zCounter = 20
let dragState = null
// 指针事件可能一帧内来多次:合并到下一帧统一写一次坐标,避免高频触发 Vue 更新与布局抖动
let dragRaf = 0
let pendingPointer = null
/** 长按刚结束时的 click 要吞掉(否则松手会顺带把卡片抬到最前/触发一次点击) */
let suppressClickUntil = 0

const bringToFront = (w) => {
  if (Date.now() < suppressClickUntil) return
  zCounter = Math.min(zCounter + 1, 59)
  w._z = zCounter
}

/** 拖拽起点统一入口:小条直接拖与触屏长按拖都从这里进 */
const beginDrag = (w, pointerId, clientX, clientY) => {
  w._dragging = true
  zCounter = Math.min(zCounter + 1, 59)
  w._z = zCounter
  dragState = { w, pointerId, startX: clientX, startY: clientY, startXf: w.x, startYf: w.y }
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
  window.addEventListener('pointercancel', onPointerUp)
}

// 统一用 Pointer Events:鼠标、触屏、触控笔同一套逻辑(平板/触屏笔记本也能拖拽与缩放)
const onDragStart = (e, w) => {
  if (e.pointerType === 'mouse' && e.button !== 0) return
  if (e.target.classList.contains('resize-corner') || e.target.classList.contains('del-btn')) return
  e.preventDefault()
  beginDrag(w, e.pointerId, e.clientX, e.clientY)
}

// ---- 触屏长按拖拽(T7):编辑态按在卡片主体上 400ms 启动,移动超过 10px 视为想滚动、放弃 ----
const LONG_PRESS_MS = 400
const LONG_PRESS_TOLERANCE = 10
let longPressTimer = 0
let longPressInfo = null

const clearLongPress = () => {
  if (longPressTimer) {
    clearTimeout(longPressTimer)
    longPressTimer = 0
  }
  longPressInfo = null
  window.removeEventListener('pointermove', onLongPressMove)
  window.removeEventListener('pointerup', clearLongPress)
  window.removeEventListener('pointercancel', clearLongPress)
}

function onLongPressMove(e) {
  const info = longPressInfo
  if (!info || e.pointerId !== info.pointerId) return
  if (Math.hypot(e.clientX - info.x, e.clientY - info.y) > LONG_PRESS_TOLERANCE) clearLongPress()
}

const onCardPointerDown = (e, w) => {
  if (compact.value || !editMode.value || e.pointerType === 'mouse') return
  // 拖拽小条 / 缩放手柄 / 删除按钮有各自的手势,不重复接管
  if (e.target.closest?.('.drag-bar, .resize-corner, .del-btn')) return
  clearLongPress()
  longPressInfo = { w, pointerId: e.pointerId, x: e.clientX, y: e.clientY }
  window.addEventListener('pointermove', onLongPressMove)
  window.addEventListener('pointerup', clearLongPress)
  window.addEventListener('pointercancel', clearLongPress)
  longPressTimer = window.setTimeout(() => {
    const info = longPressInfo
    longPressTimer = 0
    if (!info) return
    clearLongPress()
    // 从手指当前按下的位置起拖,不跳位
    suppressClickUntil = Date.now() + 600
    beginDrag(info.w, info.pointerId, info.x, info.y)
  }, LONG_PRESS_MS)
}

const onResizeStart = (e, w) => {
  if (e.pointerType === 'mouse' && e.button !== 0) return
  w._dragging = true
  zCounter = Math.min(zCounter + 1, 59)
  w._z = zCounter
  dragState = { w, pointerId: e.pointerId, startX: e.clientX, startY: e.clientY, startW: w.w, startH: w.h, isResize: true }
  e.preventDefault()
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
  window.addEventListener('pointercancel', onPointerUp)
}

const applyDragFrame = () => {
  dragRaf = 0
  if (!dragState || !pendingPointer) return
  const e = pendingPointer
  pendingPointer = null
  const { w } = dragState
  // 像素位移折算成画布比例位移;自由布局不做栅格吸附
  const dx = (e.clientX - dragState.startX) / canvasW.value
  const dy = (e.clientY - dragState.startY) / canvasH.value
  if (dragState.isResize) {
    const nw = Math.max(MIN_W / canvasW.value, Math.min(1 - w.x, dragState.startW + dx))
    const nh = Math.max(MIN_H / canvasH.value, Math.min(1 - w.y, dragState.startH + dy))
    w.w = nw
    w.h = nh
  } else {
    w.x = Math.max(0, Math.min(1 - w.w, dragState.startXf + dx))
    w.y = Math.max(0, Math.min(1 - w.h, dragState.startYf + dy))
  }
}

const onPointerMove = (e) => {
  if (!dragState || e.pointerId !== dragState.pointerId) return
  pendingPointer = e
  if (!dragRaf) dragRaf = requestAnimationFrame(applyDragFrame)
}

const onPointerUp = (e) => {
  if (dragState && e.pointerId !== undefined && e.pointerId !== dragState.pointerId) return
  if (dragRaf) {
    cancelAnimationFrame(dragRaf)
    dragRaf = 0
  }
  // 松手前最后一帧可能还没画,先补上最终位置再提交
  if (dragState && pendingPointer) applyDragFrame()
  if (dragState) {
    dragState.w._dragging = false
    saveLayout()
  }
  dragState = null
  pendingPointer = null
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
}

onUnmounted(() => {
  if (dragRaf) cancelAnimationFrame(dragRaf)
  clearLongPress()
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
})

// ========== 从侧边栏拖入组件 ==========
const WIDGET_LABEL_KEYS = {
  feed: 'home.familyFeed',
  task: 'home.dashboard.taskReward',
  today: 'home.dashboard.today',
  weather: 'home.dashboard.weather',
  anni: 'home.upcomingEvents',
  recipe: 'home.dashboard.recipes',
  search: 'home.dashboard.searchItems',
  wish: 'home.dashboard.wishlist',
  finance: 'home.dashboard.finance',
  asset: 'home.dashboard.asset',
  health: 'home.dashboard.health',
  album: 'home.dashboard.album',
  daily: 'daily.image',
}
const widgetLabel = (type) => (WIDGET_LABEL_KEYS[type] ? t(WIDGET_LABEL_KEYS[type]) : type)
const ghostActive = ref(false)
const ghostGrown = ref(false)
const ghostX = ref(0)
const ghostY = ref(0)
const ghostLabel = ref('')

const { dragging: wdDragging, dragType: wdType, dragX: wdX, dragY: wdY, crossed: wdCrossed, onDrop } = useWidgetDrag()

watch(wdDragging, (active) => {
  if (active) {
    ghostActive.value = true
    ghostGrown.value = false
    ghostLabel.value = widgetLabel(wdType.value)
  } else {
    ghostActive.value = false
    ghostGrown.value = false
  }
})

watch(wdX, () => {
  ghostX.value = wdX.value
  ghostY.value = wdY.value
})
watch(wdCrossed, (crossed) => {
  if (crossed) {
    ghostGrown.value = true
  }
})

onDrop((type, x, y) => {
  const size = WIDGET_DEFAULT_SIZE[type] || { w: 3, h: 3 }
  const wf = size.w / COLS
  const hf = size.h / ROWS
  // 键盘或轻点添加时自动选择位置，窄屏仅改变投放展示，桌面坐标仍以比例保存。
  const wx = x == null ? (1 - wf) / 2 : Math.max(0, Math.min(1 - wf, (x - MARGIN.left) / canvasW.value))
  const wy = y == null ? (1 - hf) / 2 : Math.max(0, Math.min(1 - hf, (y - MARGIN.top - doorSignH.value) / Math.max(1, canvasH.value)))
  const widget = makeWidget({ id: type, x: wx, y: wy, w: wf, h: hf })
  widgets.value.push(widget)
  bringToFront(widget)
  saveLayout()
  // 从侧栏拖入的组件轻轻「落下」,而不是凭空出现
  nextTick(() => {
    const el = root.value?.querySelector(`[data-widget-uid="${widget.uid}"]`)
    if (el && compact.value) el.scrollIntoView({ block: 'nearest' })
    if (el && !window.matchMedia('(prefers-reduced-motion: reduce)').matches)
      gsap.from(el, { scale: 0.92, autoAlpha: 0, duration: 0.36, ease: 'back.out(1.5)' })
  })
  ElMessage.success(t('warm.addedToast', { label: widgetLabel(type) }))
})

// 下拉刷新只重拉首页各卡片数据;编辑模式下手势留给拖拽/缩放,不接管
usePullRefresh({
  target: root,
  disabled: () => editMode.value,
  onRefresh: () =>
    Promise.all([
      appStore.init(true),
      loadFeedAndTasks(),
      loadPoints(),
      loadReminders(),
      loadBookSummary(),
      loadWishes(),
      loadTodayRecipes(),
      loadItemHouses(),
      loadHealth(),
    ]),
})

onMounted(async () => {
  loadFeedAndTasks()
  loadPoints()
  loadReminders()
  loadBookSummary()
  loadWishes()
  loadTodayRecipes()
  loadItemHouses()
  // 账号里的布局对齐一次(游客/拉取失败都直接返回,不影响首屏)
  applyRemoteLayout()
  nextTick(() => {
    if (!root.value || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    ctx = gsap.context(() => {
      gsap.from('.dash-card', { y: 16, autoAlpha: 0, duration: 0.4, stagger: 0.04, ease: 'power2.out' })
    }, root.value)
  })
})
onBeforeUnmount(() => {
  ctx?.revert()
  gsap.killTweensOf('.dash-card')
})
</script>

<style scoped>
.home-page {
  min-height: 100vh;
}
/* 分享门脸:与卡片同一画布坐标系(fixed),压在光影层之下 */
.door-sign {
  position: fixed;
  z-index: 20;
}
.home-page.edit-mode {
  user-select: none;
}

/* 工具栏在编辑时持续可操作 */
.edit-toolbar {
  position: fixed;
  top: 32px;
  right: 40px;
  z-index: 70;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 16px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.6);
  backdrop-filter: blur(20px) saturate(1.2);
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow: 0 4px 16px rgba(58, 46, 34, 0.1);
  transition:
    opacity 0.3s ease,
    transform 0.3s ease;
}
html.dark .edit-toolbar {
  background: rgba(var(--color-card-rgb), 0.6);
  border-color: rgba(255, 255, 255, 0.1);
}
.edit-label {
  font-size: 12px;
  opacity: 0.6;
}

/* 卡片通用 */
.dash-card {
  position: fixed;
  z-index: 20;
  display: flex;
  flex-direction: column;
  background: rgba(255, 255, 255, 0.42);
  backdrop-filter: blur(28px) saturate(1.4);
  -webkit-backdrop-filter: blur(28px) saturate(1.4);
  border: 1px solid rgba(255, 255, 255, 0.5);
  border-radius: 20px;
  box-shadow:
    0 8px 28px rgba(58, 46, 34, 0.1),
    inset 0 1px 0 rgba(255, 255, 255, 0.6);
  color: #3a2e22;
  overflow: hidden;
  transition:
    box-shadow 0.25s ease,
    scale 0.2s var(--ease-spring);
  contain: layout style;
}
.dash-card:not(.edit-active):hover {
  box-shadow: 0 12px 40px rgba(58, 46, 34, 0.18);
}
.dash-card.edit-active {
  cursor: default;
  border-color: rgba(var(--color-brand-rgb), 0.3);
  box-shadow: 0 4px 16px rgba(var(--color-brand-rgb), 0.15);
  /* 编辑态整卡可长按拖动:不允许浏览器把手指动作当成滚动,也不弹系统长按菜单 */
  touch-action: none;
  user-select: none;
  -webkit-touch-callout: none;
  transition:
    left 0.15s cubic-bezier(0.4, 0, 0.2, 1),
    top 0.15s cubic-bezier(0.4, 0, 0.2, 1),
    width 0.15s cubic-bezier(0.4, 0, 0.2, 1),
    height 0.15s cubic-bezier(0.4, 0, 0.2, 1),
    box-shadow 0.25s ease,
    scale 0.2s var(--ease-spring);
}
.dash-card.dragging {
  opacity: 0.94;
  cursor: grabbing;
  scale: 1.012;
  box-shadow:
    0 20px 48px rgba(58, 46, 34, 0.2),
    inset 0 1px 0 rgba(255, 255, 255, 0.6);
  transition:
    box-shadow 0.2s ease,
    scale 0.18s ease;
  /* 拖拽期间才提示合成层,松手即撤,避免常驻占用显存 */
  will-change: left, top, width, height;
}
html.dark .dash-card {
  background: rgba(var(--color-card-rgb), 0.5);
  border-color: rgba(255, 255, 255, 0.1);
  color: #e8dcc8;
  box-shadow:
    0 8px 28px rgba(0, 0, 0, 0.25),
    inset 0 1px 0 rgba(255, 255, 255, 0.06);
}

.card-inner {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 0;
}
.dash-card.edit-active .card-inner {
  pointer-events: none;
}
.card-head {
  padding: 10px 18px 6px;
  font-size: 13px;
  font-weight: 600;
  opacity: 0.7;
  flex-shrink: 0;
  transition:
    opacity 0.3s ease,
    max-height 0.3s ease,
    padding 0.3s ease,
    margin 0.3s ease;
  max-height: 30px;
  overflow: hidden;
}
html.dark .card-head {
  opacity: 0.75;
}
/* h=1时标题行消失,内容占满 */
.dash-card.h-1 .card-head {
  opacity: 0;
  max-height: 0;
  padding: 0;
  margin: 0;
}
.dash-card.h-1 .card-scroll {
  padding-top: 10px;
}
.card-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 0 18px 14px;
  min-height: 0;
  transform: translateZ(0);
}
.card-scroll::-webkit-scrollbar {
  width: 0;
}
.card-more {
  font-size: 13px;
  color: var(--color-brand);
  text-decoration: none;
  padding: 0 18px 10px;
  display: block;
  font-weight: 500;
  transition:
    color 0.15s,
    transform 0.15s;
}
.card-more:hover {
  color: #a06a4e;
}
html.dark .card-more {
  color: var(--color-brand);
}
.empty-hint {
  text-align: center;
  padding: 16px 12px;
  font-size: 13px;
  opacity: 0.4;
  font-style: italic;
}
.widget-empty {
  font-size: 12px;
  color: #9a9088;
  padding: 14px 0;
  text-align: center;
  line-height: 1.6;
}
.widget-empty-hint {
  font-size: 11px;
  color: #b0a89e;
  margin-top: 4px;
}
html.dark .widget-empty {
  color: rgba(232, 220, 200, 0.3);
}

/* 拖拽条/删除/缩放:拖拽条与缩放角正常模式悬停浮现、编辑模式常显,无需进编辑模式即可直接调整 */
.drag-bar {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: grab;
  z-index: 9;
  opacity: 0;
  transition: opacity 0.2s ease;
}
.dash-card:hover .drag-bar,
.dash-card.edit-active .drag-bar {
  opacity: 1;
}
.dash-card.edit-active .drag-bar {
  position: static;
  flex-shrink: 0;
}
.drag-bar:active {
  cursor: grabbing;
}
.grip {
  width: 32px;
  height: 3px;
  border-radius: 2px;
  background: rgba(var(--color-brand-rgb), 0.3);
}
.del-btn {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 50%;
  background: rgba(201, 116, 116, 0.15);
  color: var(--color-danger);
  font-size: 11px;
  cursor: pointer;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: center;
}
.del-btn:hover {
  background: rgba(201, 116, 116, 0.3);
}
.resize-corner {
  position: absolute;
  bottom: 0;
  right: 0;
  width: 18px;
  height: 18px;
  cursor: nwse-resize;
  background: linear-gradient(135deg, transparent 50%, rgba(var(--color-brand-rgb), 0.25) 50%);
  border-bottom-right-radius: 20px;
  z-index: 10;
  opacity: 0;
  transition: opacity 0.2s ease;
}
.dash-card:hover .resize-corner,
.dash-card.edit-active .resize-corner {
  opacity: 1;
}
/* 触屏:编辑态拖拽条与缩放手柄都要够大、且手柄上不触发页面滚动,否则手指一按就被浏览器当成滚动抢走 */
.dash-card.edit-active .drag-bar,
.resize-corner {
  touch-action: none;
}
@media (pointer: coarse) {
  .dash-card.edit-active .drag-bar {
    height: 26px;
  }
  .dash-card.edit-active .grip {
    width: 44px;
    height: 4px;
  }
  .resize-corner {
    width: 36px;
    height: 36px;
  }
  .del-btn {
    width: 28px;
    height: 28px;
  }
}

/* 家人动态 */
.feed-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-bottom: 10px;
  cursor: pointer;
}
.feed-avatar {
  flex-shrink: 0;
}
.feed-content {
  flex: 1;
  min-width: 0;
  margin-top: 2px;
}
.feed-nick {
  font-size: 12px;
  font-weight: 600;
  color: rgba(58, 46, 34, 0.8);
  margin-bottom: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
html.dark .feed-nick {
  color: rgba(232, 220, 200, 0.8);
}
.feed-bubble {
  background: rgba(255, 255, 255, 0.4);
  border-radius: 4px 14px 14px 14px;
  padding: 8px 12px;
  transition:
    background 0.2s,
    transform 0.2s;
}
.feed-row:hover .feed-bubble {
  background: rgba(255, 255, 255, 0.6);
}
html.dark .feed-bubble {
  background: rgba(255, 255, 255, 0.06);
}
html.dark .feed-row:hover .feed-bubble {
  background: rgba(255, 255, 255, 0.1);
}
.bubble-type {
  font-size: 11px;
  opacity: 0.4;
  margin-bottom: 2px;
}
.bubble-body {
  font-size: 13px;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.bubble-time {
  font-size: 10px;
  opacity: 0.3;
  margin-top: 3px;
  text-align: right;
}

/* 任务 */
.task-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
}
.task-row:hover {
  background: rgba(58, 46, 34, 0.05);
}
html.dark .task-row:hover {
  background: rgba(255, 255, 255, 0.04);
}
.task-reward {
  font-size: 16px;
}
.task-info {
  flex: 1;
  min-width: 0;
}
.task-title {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.task-meta {
  font-size: 11px;
  opacity: 0.4;
  margin-top: 2px;
  display: flex;
  align-items: center;
  gap: 4px;
}
.task-status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex-shrink: 0;
  background: #c9a876;
}
.task-status-dot.s-0 {
  background: #c9a876;
}
.task-status-dot.s-1 {
  background: #6b9b6b;
}
.task-status-dot.s-2 {
  background: #d4a843;
}
.task-status-dot.s-3 {
  background: #8a9a8a;
}
.task-status-dot.s-4 {
  background: #b06a58;
  opacity: 0.5;
}
html.dark .task-status-dot.s-0 {
  background: #c4a884;
}
html.dark .task-status-dot.s-1 {
  background: #7dba7d;
}
html.dark .task-status-dot.s-2 {
  background: #d4b86a;
}
html.dark .task-status-dot.s-3 {
  background: #6a7a6a;
}
html.dark .task-status-dot.s-4 {
  background: #c97474;
  opacity: 0.5;
}

/* 今日 */
.today-points {
  display: flex;
  align-items: center;
  gap: 14px;
  /* 下边距走 margin 而不是 padding:padding 只加在盒子下沿会把子元素的中线拉离盒中线 */
  padding: 2px 0 0;
  margin-bottom: 10px;
}
.tp-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 10px;
  transition: background 0.2s;
}
.tp-item:hover {
  background: rgba(58, 46, 34, 0.05);
}
html.dark .tp-item:hover {
  background: rgba(255, 255, 255, 0.04);
}
.tp-num {
  font-size: 20px;
  font-weight: 700;
  color: #a8483a;
  line-height: 1;
}
.tp-label {
  font-size: 11px;
  opacity: 0.45;
  margin-top: 3px;
}
html.dark .tp-num {
  color: var(--color-brand);
}
.today-reminders {
  border-top: 1px solid rgba(58, 46, 34, 0.06);
  padding-top: 4px;
}
html.dark .today-reminders {
  border-color: rgba(232, 220, 200, 0.05);
}
.today-reminder {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 4px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
}
.today-reminder:hover {
  background: rgba(58, 46, 34, 0.04);
}
html.dark .today-reminder:hover {
  background: rgba(255, 255, 255, 0.04);
}
.tr-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #c9a876;
  flex-shrink: 0;
}
.tr-dot.plan {
  background: var(--color-primary);
}
.tr-kind {
  font-size: 10px;
  line-height: 1;
  padding: 2px 5px;
  border-radius: 6px;
  color: var(--color-text-secondary);
  background: rgba(58, 46, 34, 0.06);
  flex-shrink: 0;
}
.tr-kind.plan {
  color: var(--color-primary);
  background: rgba(46, 116, 181, 0.1);
}
.tr-overdue {
  font-size: 10px;
  line-height: 1;
  padding: 2px 5px;
  border-radius: 6px;
  color: var(--color-danger, #c45656);
  background: rgba(196, 86, 86, 0.1);
  flex-shrink: 0;
}
html.dark .tr-kind {
  background: rgba(255, 255, 255, 0.08);
}
.tr-title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tr-time {
  font-size: 11px;
  opacity: 0.35;
  font-variant-numeric: tabular-nums;
}

/* 天气(精简:图标+当前温度+今日最低最高+文字;点击进详情页) */
.weather-scroll {
  text-align: center;
}
.weather-clickable {
  cursor: pointer;
}
.weather-main {
  padding: 10px 12px 12px;
}
.weather-city {
  font-size: 13px;
  opacity: 0.5;
}
.weather-current {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 4px 0 2px;
}
.weather-icon-float {
  font-size: 36px;
  animation: icon-float 3s ease-in-out infinite;
  display: inline-block;
}
@keyframes icon-float {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-4px);
  }
}
.weather-temp-large {
  font-size: 42px;
  font-weight: 700;
  line-height: 1;
}
.temp-unit {
  font-size: 24px;
  opacity: 0.6;
}
.weather-hilo {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  margin-left: 4px;
}
.wh-item {
  font-size: 12px;
  font-weight: 600;
  line-height: 1.1;
  opacity: 0.75;
  font-variant-numeric: tabular-nums;
}
.wh-hi {
  color: #c07a4a;
}
.wh-lo {
  color: #6a8ab0;
}
.weather-condition {
  font-size: 14px;
  opacity: 0.7;
  font-weight: 500;
}
/* 巨大档关键指标(湿度/风力/PM2.5) */
.weather-metrics {
  margin-top: 10px;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px;
}
.wm-cell {
  background: rgba(255, 255, 255, 0.42);
  border-radius: 8px;
  padding: 6px 4px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
html.dark .wm-cell {
  background: rgba(255, 255, 255, 0.06);
}
.wm-k {
  font-size: 10px;
  opacity: 0.45;
}
.wm-v {
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.weather-loading-text {
  font-size: 13px;
  opacity: 0.4;
  padding: 20px;
}
.weather-forecast {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  text-align: left;
}
.wf-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  padding: 3px 6px;
  border-radius: 6px;
}
.wf-row:hover {
  background: rgba(58, 46, 34, 0.04);
}
html.dark .wf-row:hover {
  background: rgba(255, 255, 255, 0.04);
}
.wf-date {
  width: 44px;
  opacity: 0.6;
  flex-shrink: 0;
}
.wf-icon {
  font-size: 16px;
  flex-shrink: 0;
}
.wf-range {
  flex: 1;
  text-align: right;
  font-variant-numeric: tabular-nums;
  opacity: 0.8;
}

/* 纪念日 */
.anni-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 6px;
  border-bottom: 1px solid rgba(58, 46, 34, 0.05);
  cursor: pointer;
  transition: background 0.2s;
}
.anni-row:last-child {
  border-bottom: none;
}
.anni-row:hover {
  background: rgba(58, 46, 34, 0.04);
  border-radius: 8px;
}
html.dark .anni-row {
  border-color: rgba(232, 220, 200, 0.05);
}
html.dark .anni-row:hover {
  background: rgba(255, 255, 255, 0.04);
}
.anni-info {
  flex: 1;
  min-width: 0;
}
.anni-name {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.anni-shared {
  display: inline-block;
  margin-left: 6px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--color-card-2);
  color: var(--color-text-secondary);
  font-size: 10px;
  font-weight: 400;
  vertical-align: 1px;
}
.anni-date {
  font-size: 11px;
  opacity: 0.4;
  margin-top: 2px;
}
.anni-days {
  display: flex;
  align-items: baseline;
  gap: 2px;
  flex-shrink: 0;
  margin-left: 6px;
}
.days-num {
  font-size: 20px;
  font-weight: 700;
  color: #a8483a;
}
.days-unit {
  font-size: 11px;
  opacity: 0.5;
}
html.dark .days-num {
  color: var(--color-brand);
}

/* 愿望单 */
.wish-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.wish-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #3a2e22;
  padding: 4px 6px;
  border-radius: 8px;
  transition: background 0.2s;
}
html.dark .wish-item {
  color: #e8dcc8;
}
.wish-item.done {
  opacity: 0.4;
  text-decoration: line-through;
}
.wish-item:hover {
  background: rgba(58, 46, 34, 0.04);
}
html.dark .wish-item:hover {
  background: rgba(255, 255, 255, 0.04);
}
.wish-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex-shrink: 0;
  background: #c4a884;
}
.wish-dot.ACHIEVED {
  background: #6b9b6b;
}
.wish-dot.ABANDONED {
  background: #b06a58;
}
.wish-name {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 寻物(item 页缩小版):前端搜索改为上/下一个导航,不再用扁平列表 */

/* 菜谱 */
.recipe-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.recipe-item {
  display: flex;
  align-items: center;
  gap: 10px;
  text-decoration: none;
  padding: 4px 6px;
  border-radius: 8px;
  transition: background 0.2s;
}
.recipe-item:hover {
  background: rgba(58, 46, 34, 0.04);
}
html.dark .recipe-item:hover {
  background: rgba(255, 255, 255, 0.04);
}
.recipe-cover {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
}
.recipe-cover.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #ede5d8;
  font-size: 16px;
}
html.dark .recipe-cover.placeholder {
  background: rgba(232, 220, 200, 0.06);
}
.recipe-name {
  font-size: 12px;
  font-weight: 500;
  color: #3a2e22;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
html.dark .recipe-name {
  color: #e8dcc8;
}

/* 收支 */
.finance-body {
  display: flex;
  gap: 20px;
  padding: 4px 18px 8px;
}
/* 资产卡:净资产一行大字 + 三行拆分(小档只留净资产,避免挤) */
.asset-body {
  padding: 4px 18px 8px;
  min-height: 0;
  overflow: hidden;
}
.asset-net {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.asset-net-label {
  font-size: 10px;
  color: var(--color-text-secondary);
}
.asset-net-val {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--color-text);
}
.asset-breakdown {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.asset-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: var(--color-text-secondary, #999);
  font-variant-numeric: tabular-nums;
}
.asset-row.is-muted {
  opacity: 0.6;
}
.asset-note {
  margin-top: 6px;
  font-size: 10px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
/* 健康卡:睡眠大字 + 7 天微条形图 + 步数/静息心率两行 */
.health-body {
  padding: 4px 18px 6px;
  min-height: 0;
  overflow: hidden;
}
.health-top {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
}
.health-sleep {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.health-sleep-val {
  font-size: 20px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--color-text);
  white-space: nowrap;
}
.health-sleep-label {
  font-size: 10px;
  color: var(--color-text-secondary);
}
.health-spark {
  flex: 0 0 78px;
  height: 34px;
  overflow: visible;
}
.health-spark rect {
  fill: var(--health-bar, var(--color-primary));
  opacity: 0.55;
}
.health-spark rect:last-child {
  opacity: 0.95;
}
.health-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-secondary, #999);
  font-variant-numeric: tabular-nums;
}
.health-row-val {
  color: var(--color-text);
  font-weight: 600;
}
.fin-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.fin-label {
  font-size: 10px;
  color: var(--color-text-secondary);
}
.fin-val {
  font-size: 18px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.fin-val.income {
  color: var(--color-income);
}
.fin-val.expense {
  color: var(--color-expense);
}
/* 理财持仓行:本月收支下面一条,小一号字,整行可点进理财页签 */
.fin-holding {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 18px 4px;
  padding: 5px 10px;
  border-radius: 8px;
  background: rgba(160, 140, 110, 0.08);
  color: inherit;
  text-decoration: none;
  font-size: 12px;
  line-height: 1.4;
  transition: background 0.2s;
}
.fin-holding:hover {
  background: rgba(160, 140, 110, 0.16);
}
.fin-holding-label {
  font-size: 10px;
  color: var(--color-text-secondary);
}
.fin-holding-val {
  font-size: 14px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.fin-holding-count {
  margin-left: auto;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}

/* 音乐 */
.music-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.music-pl-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-brand);
  margin-bottom: 4px;
}
html.dark .music-pl-name {
  color: var(--color-brand);
}
.music-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 6px;
  border-radius: 8px;
  transition: background 0.2s;
}
.music-item:hover {
  background: rgba(58, 46, 34, 0.04);
}
html.dark .music-item:hover {
  background: rgba(255, 255, 255, 0.04);
}
.music-title {
  font-size: 12px;
  font-weight: 500;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #3a2e22;
}
html.dark .music-title {
  color: #e8dcc8;
}
.music-artist {
  font-size: 10px;
  opacity: 0.4;
  flex-shrink: 0;
}
.music-empty-icon {
  font-size: 28px;
  margin-bottom: 4px;
}

/* 拍立得(照片可溢出组件边界,z-index高于其他卡片) */
.album-container {
  position: relative;
  width: 100%;
  flex: 1;
  overflow: visible;
}
.polaroid-stack {
  position: relative;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.polaroid-pos {
  position: absolute;
  top: 50%;
  left: 50%;
  width: var(--polaroid-w, 120px);
  margin-left: calc(var(--polaroid-w, 120px) / -2);
  margin-top: calc(var(--polaroid-w, 120px) * -0.567);
  pointer-events: auto;
}
.polaroid {
  background: #fff;
  padding: 6px 6px 22px;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.25);
  border-radius: 2px;
  cursor: pointer;
  transition: transform 0.3s ease;
}
.polaroid:hover {
  transform: scale(1.15);
  z-index: 99 !important;
}
.polaroid-pos:hover {
  z-index: 99 !important;
}
.polaroid img {
  width: 100%;
  aspect-ratio: 4/3;
  object-fit: cover;
  display: block;
}
.polaroid-caption {
  position: absolute;
  bottom: 4px;
  left: 4px;
  right: 4px;
  font-size: 9px;
  color: #5a4a3a;
  text-align: center;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.album-closed {
  position: absolute;
  top: 50%;
  left: 50%;
  aspect-ratio: 4/3;
  transform: translate(-50%, -50%);
  cursor: pointer;
  perspective: 1100px;
}
.album-book {
  position: relative;
  width: 100%;
  height: 100%;
  transform-style: preserve-3d;
}
/* 内页:封面翻开后露出的照片轮播(去 overflow:hidden 以免压平 3D 翻页) */
.album-page {
  position: absolute;
  inset: 0;
  perspective: 900px;
  border-radius: 4px;
  background: linear-gradient(160deg, #fbf6ec 0%, #f3ead7 100%);
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.25);
}
/* 翻页照片卡片:管 3D 翻转(不淡出);正面照片/背面纸感背景各自淡出,避免 opacity 压平 preserve-3d */
.album-page-card {
  position: absolute;
  inset: 0;
  transform-style: preserve-3d;
  transform-origin: left center;
  transition: transform 1.5s ease;
}
.album-page-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  border-radius: 4px;
  backface-visibility: hidden;
  transition: opacity 1.5s ease;
}
.album-page-back {
  position: absolute;
  inset: 0;
  backface-visibility: hidden;
  transform: rotateY(180deg);
  background: linear-gradient(160deg, #fdfaf3 0%, #f5eedd 100%);
  border-radius: 4px;
  transition: opacity 1.5s ease;
}
.album-page-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 12px;
  font-size: 12px;
  color: #8b6f47;
}
/* 封面:沿书脊翻到 145° 露出内衬;合上时对称地从 145° 回到 0°,与翻开同一节奏(1.5s) */
.album-cover {
  position: absolute;
  inset: 0;
  transform-style: preserve-3d;
  transform-origin: left center;
  transform: rotateY(0deg);
  transition: transform 1.5s ease-in-out;
}
/* 封面正面:老式皮质相册封面图(asset 为 800×600 预压缩版,勿直接换回 1.4MB 原图) */
.album-cover-front {
  position: absolute;
  inset: 0;
  backface-visibility: hidden;
  border-radius: 4px;
  overflow: hidden;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.3);
  transition: opacity 1.5s ease-in-out;
}
.album-cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.album-cover-back {
  position: absolute;
  inset: 0;
  backface-visibility: hidden;
  transform: rotateY(180deg);
  background: linear-gradient(160deg, #f3ead7 0%, #e7d9be 100%);
  border-radius: 4px;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.25);
  transition: opacity 1.5s ease-in-out;
}
.album-book.open .album-cover {
  transform: rotateY(-145deg);
}
.album-book.open .album-cover-front {
  opacity: 0;
}
.album-book.open .album-cover-back {
  opacity: 0;
}
/* 旧照片翻页:卡片翻转 145°(1.5s),正/背面各自淡出(1.5s),置于上层;新照片静躺不动,置于下层等待被翻开 */
.album-page-leave-active {
  z-index: 2;
}
.album-page-leave-to {
  transform: rotateY(-145deg);
}
.album-page-leave-to .album-page-img {
  opacity: 0;
}
.album-page-leave-to .album-page-back {
  opacity: 0;
}
.album-page-enter-active {
  z-index: 1;
}

/* album卡片本身允许溢出,拍立得z-index高于其他卡片 */
.dash-card.album {
  overflow: visible;
}
.dash-card.album .card-inner {
  overflow: visible;
}
.dash-card.album .polaroid-stack {
  z-index: 40;
}

/* 拖拽幽灵 */
.drag-ghost {
  position: fixed;
  z-index: var(--z-immersive);
  width: 80px;
  height: 60px;
  margin-left: -40px;
  margin-top: -30px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(var(--color-brand-rgb), 0.3);
  backdrop-filter: blur(12px);
  border: 1px solid rgba(var(--color-brand-rgb), 0.4);
  border-radius: 14px;
  pointer-events: none;
  transform: scale(0.3);
  transition:
    transform 0.3s cubic-bezier(0.34, 1.56, 0.64, 1),
    background 0.3s;
}
.drag-ghost.ghost-grown {
  transform: scale(1);
  background: rgba(var(--color-brand-rgb), 0.15);
  width: 200px;
  height: 150px;
  margin-left: -100px;
  margin-top: -75px;
}
.ghost-label {
  font-size: 12px;
  font-weight: 600;
  color: #3a2e22;
  white-space: nowrap;
}
html.dark .ghost-label {
  color: #e8dcc8;
}

/* ===== P3 天气 AI 生图底图(渐变+毛玻璃兜底) ===== */
.dash-card.weather .card-inner {
  position: relative;
  z-index: 1;
}
.dash-card.weather .card-inner > .card-head,
.dash-card.weather .card-inner > .card-scroll {
  position: relative;
  z-index: 1;
}
.weather-bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  border-radius: 20px;
  pointer-events: none;
}
.weather-bg-img {
  position: absolute;
  inset: -8%;
  background-size: cover;
  background-position: center;
  filter: saturate(1.08) contrast(1.02);
  transition: opacity 0.4s ease;
}
.weather-bg-grad {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    115deg,
    rgba(255, 255, 255, 0.82) 0%,
    rgba(255, 255, 255, 0.5) 34%,
    rgba(255, 255, 255, 0.14) 62%,
    rgba(255, 255, 255, 0.05) 100%
  );
}
html.dark .weather-bg-grad {
  background: linear-gradient(
    115deg,
    rgba(var(--color-card-rgb), 0.8) 0%,
    rgba(var(--color-card-rgb), 0.5) 34%,
    rgba(var(--color-card-rgb), 0.16) 62%,
    rgba(var(--color-card-rgb), 0.06) 100%
  );
}
/* ===== P3 寻物组件 = 缩小版 item 页:户型图自适应大小 + 命中放大居中 + 上/下一个导航 ===== */
.dash-card.search .card-scroll {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0 14px 8px;
}
.fp-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
  border-radius: 16px;
  overflow: hidden;
  border: 1px solid rgba(var(--color-brand-rgb), 0.22);
  background: #f6efe4;
}
html.dark .fp-wrap {
  border-color: rgba(var(--color-brand-rgb), 0.15);
  background: var(--color-card-2);
}
.fp-no-plan {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: var(--color-text-secondary);
  padding: 0 12px;
  text-align: center;
}
/* 当前命中物品 */
.fp-match-chip {
  font: inherit;
  text-align: left;
  min-height: 40px;
  cursor: pointer;
  position: absolute;
  left: 8px;
  top: 8px;
  max-width: calc(100% - 16px);
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 5px 9px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.66);
  backdrop-filter: blur(10px) saturate(1.2);
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow: 0 4px 12px rgba(58, 46, 34, 0.14);
  z-index: 2;
  pointer-events: auto;
}
html.dark .fp-match-chip {
  background: rgba(var(--color-card-rgb), 0.72);
  border-color: rgba(255, 255, 255, 0.1);
}
.fm-name {
  font-size: 12px;
  font-weight: 600;
  color: #3a2e22;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.fm-src {
  font-style: normal;
  font-size: 9px;
  font-weight: 600;
  color: #b8860b;
  background: rgba(232, 160, 48, 0.16);
  border-radius: 6px;
  padding: 1px 5px;
  margin-left: 6px;
  vertical-align: 1px;
}
.fm-loc {
  font-size: 10px;
  color: #9a9088;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
html.dark .fm-name {
  color: #e8dcc8;
}
html.dark .fm-src {
  color: #e8b04b;
  background: rgba(232, 176, 75, 0.16);
}
html.dark .fm-loc {
  color: rgba(232, 220, 200, 0.5);
}
/* 搜索进行/无结果提示(覆盖在户型图上,居中) */
.fp-search-hint {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  font-size: 11px;
  color: #9a9088;
  padding: 6px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(10px) saturate(1.2);
  border: 1px solid rgba(255, 255, 255, 0.5);
  z-index: 2;
  pointer-events: none;
  white-space: nowrap;
}
html.dark .fp-search-hint {
  color: rgba(232, 220, 200, 0.55);
  background: rgba(var(--color-card-rgb), 0.72);
  border-color: rgba(255, 255, 255, 0.1);
}
/* 上/下一个 命中导航(左右箭头) */
.fp-nav {
  position: absolute;
  left: 50%;
  bottom: 10px;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(12px) saturate(1.2);
  border: 1px solid rgba(255, 255, 255, 0.55);
  box-shadow: 0 4px 14px rgba(58, 46, 34, 0.16);
  z-index: 2;
}
html.dark .fp-nav {
  background: rgba(var(--color-card-rgb), 0.78);
  border-color: rgba(255, 255, 255, 0.1);
}
.fp-nav-btn {
  width: 26px;
  height: 26px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1px solid rgba(var(--color-brand-rgb), 0.4);
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  transition:
    background 0.2s,
    transform 0.2s,
    color 0.2s,
    opacity 0.2s;
}
.fp-nav-btn:hover:not(:disabled) {
  background: rgba(var(--color-brand-rgb), 0.28);
  color: #a06a4e;
  transform: scale(1.08);
}
.fp-nav-btn:active:not(:disabled) {
  transform: scale(0.94);
}
.fp-nav-btn:disabled {
  opacity: 0.32;
  cursor: default;
}
html.dark .fp-nav-btn {
  border-color: rgba(var(--color-brand-rgb), 0.35);
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
}
.fp-nav-count {
  font-size: 11px;
  font-weight: 600;
  color: #3a2e22;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.3px;
  min-width: 30px;
  text-align: center;
}
html.dark .fp-nav-count {
  color: #e8dcc8;
}
.search-input-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
}
.search-input-row .el-input {
  flex: 1;
}
.voice-btn {
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1px solid rgba(var(--color-brand-rgb), 0.4);
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
  cursor: pointer;
  font-size: 15px;
  transition:
    background 0.2s,
    transform 0.2s;
}
.voice-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.25);
}
.voice-btn.on {
  background: rgba(201, 116, 116, 0.28);
  color: var(--color-danger);
  animation: voicePulse 1s ease-in-out infinite;
}
@keyframes voicePulse {
  0%,
  100% {
    transform: scale(1);
  }
  50% {
    transform: scale(1.12);
  }
}
html.dark .voice-btn {
  border-color: rgba(var(--color-brand-rgb), 0.35);
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
}
html.dark .voice-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.22);
}

/* 每日一图 / 每日知识 + 右下角加号 */
.dash-card.daily .card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.daily-next {
  all: unset;
  margin-left: auto;
  cursor: pointer;
  font-size: 13px;
  opacity: 0.45;
  transition:
    opacity 0.2s,
    color 0.2s;
}
.daily-next:hover {
  opacity: 1;
  color: var(--color-brand);
}
.daily-scroll {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.daily-pic {
  position: relative;
  flex: 1;
  min-height: 60px;
  border-radius: 12px;
  overflow: hidden;
  background: rgba(var(--color-card-rgb), 0.4);
}
.daily-pic img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.daily-cap {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 6px 9px;
  font-size: 10.5px;
  color: #fff;
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.55));
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.daily-know {
  flex-shrink: 0;
  font-size: 12.5px;
  line-height: 1.5;
  color: #776e62;
}
html.dark .daily-know {
  color: #9a9088;
}
.daily-add-fab {
  position: fixed;
  right: 24px;
  bottom: 88px;
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.5);
  background: rgba(255, 255, 255, 0.72);
  color: #3a2e22;
  font-size: 26px;
  line-height: 1;
  cursor: pointer;
  z-index: 80;
  box-shadow: 0 8px 28px rgba(58, 46, 34, 0.16);
  transition:
    transform 0.15s,
    box-shadow 0.15s;
}
.daily-add-fab:hover {
  transform: translateY(-2px);
  box-shadow: 0 12px 32px rgba(58, 46, 34, 0.22);
}
html.dark .daily-add-fab {
  background: rgba(var(--color-card-rgb), 0.72);
  border-color: rgba(255, 255, 255, 0.1);
  color: #e8dcc8;
}

/* Transition */
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

/* 窄窗/短窗用独立的文档流布局，不把重排结果写回桌面偏好。 */
.compact-dashboard {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 290px), 1fr));
  align-content: start;
  gap: 16px;
  padding: 16px 16px 96px;
}
.compact-dashboard .dash-card,
.compact-dashboard .door-sign {
  position: relative;
  min-width: 0;
  touch-action: auto;
}
.compact-dashboard .door-sign,
.compact-dashboard .edit-toolbar {
  grid-column: 1 / -1;
}
.compact-dashboard .edit-toolbar {
  position: sticky;
  top: 8px;
  justify-content: flex-end;
  flex-wrap: wrap;
  background: var(--color-card);
}
.compact-dashboard .daily-add-fab {
  position: relative;
  inset: auto;
  justify-self: center;
  align-self: center;
}
</style>
