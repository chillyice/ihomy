<template>
  <div class="page" v-loading="loading">
    <Breadcrumb :items="[{ label: $t('kitchen.title'), to: '/kitchen' }, { label: $t('kitchen.recipeDetail') }]" />

    <div v-if="recipe" ref="detail" class="recipe-content" @play.capture="solo">
      <RecipeFollow
        v-if="following !== null && steps.length"
        :name="recipe.name"
        :recipe-id="String(recipe.id)"
        :steps="steps"
        :start="following"
        :tap-action="tapAction"
        :restored="restored"
        @save="persist"
        @finish="finish"
        :ingredients="ingredients"
        :equipment="equipment"
        @close="closeGuide"
      />
      <!-- 顶部:封面 + 基础信息 -->
      <div class="recipe-header paper-surface" :class="{ 'no-cover': !recipe.coverImage }">
        <div v-if="recipe.coverImage" class="cover-wrap">
          <img :src="recipe.coverImage" :alt="recipe.name" class="cover" />
        </div>
        <div class="info">
          <div class="recipe-summary">
            <div class="recipe-title">
              <h1 class="name">{{ recipe.name }}</h1>
              <el-dropdown v-if="canEdit" trigger="click" placement="bottom-end">
                <el-button text circle class="manage-recipe" :aria-label="$t('kitchen.guide.recipeActions')">
                  <el-icon><MoreFilled /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item :icon="Edit" @click="$router.push(`/kitchen/recipe/${recipe.id}/edit`)">{{
                      $t('kitchen.editRecipe')
                    }}</el-dropdown-item>
                    <el-dropdown-item divided :icon="Delete" @click="onDelete"
                      ><span class="danger-action">{{ $t('kitchen.guide.deleteRecipe') }}</span></el-dropdown-item
                    >
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
            <div class="meta-row">
              <span class="meta-item">
                <span class="meta-label">{{ $t('kitchen.cuisine') }}:</span>
                {{ dictText($t, 'recipe_cuisine', recipe.cuisine) }}
              </span>
              <span class="meta-item">
                <span class="meta-label">{{ $t('kitchen.category') }}:</span>
                {{ dictText($t, 'recipe_category', recipe.category) }}
              </span>
              <span v-if="recipe.flavor" class="meta-item">
                <span class="meta-label">{{ $t('kitchen.flavor') }}:</span>
                {{ dictText($t, 'recipe_flavor', recipe.flavor) }}
              </span>
            </div>
            <p v-if="recipe.description" class="desc">{{ recipe.description }}</p>
            <div v-if="recipe.authorName" class="author">
              <el-icon><User /></el-icon>
              {{ $t('kitchen.author') }}: {{ recipe.authorName }}
            </div>
          </div>
          <div class="recipe-controls">
            <div v-if="steps.length" class="start">
              <el-button type="primary" size="large" @click="follow(saved?.step ?? 0)"
                ><el-icon><VideoPlay /></el-icon
                >{{ saved ? $t('kitchen.guide.resumeCooking', { n: saved.step + 1 }) : $t('kitchen.guide.start') }}</el-button
              >
            </div>
            <div class="actions">
              <TouchBind kind="RECIPE" :id="recipe.id" />
              <el-button v-if="saved && steps.length" text @click="restart">{{ $t('kitchen.guide.restartCooking') }}</el-button>
            </div>
          </div>
        </div>
      </div>

      <KitchenTimer
        v-if="isNativeApp() && userStore.isLoggedIn"
        :recipe="[recipe.name, ...steps.map((st) => st.content)].filter(Boolean).join('\n')"
      />
      <!-- 三段:素材 / 设备 / 步骤 -->
      <div class="sections">
        <!-- 素材 -->
        <section v-if="ingredients.length" class="block">
          <h2 class="block-title">
            <el-icon><Goods /></el-icon> {{ $t('kitchen.ingredients') }}
          </h2>
          <div class="ingredient-list">
            <div v-for="(ing, i) in ingredients" :key="i" class="ingredient-item glass">
              <span class="ing-name">{{ ing.name }}</span>
              <span v-if="ing.quantity" class="ing-qty">{{ ing.quantity }}{{ ing.unit || '' }}</span>
            </div>
          </div>
        </section>

        <!-- 设备 -->
        <section v-if="equipment.length" class="block">
          <h2 class="block-title">
            <el-icon><Box /></el-icon> {{ $t('kitchen.equipment') }}
          </h2>
          <div class="equipment-list">
            <div v-for="(eq, i) in equipment" :key="i" class="equipment-item glass">
              <el-icon><Cpu /></el-icon>
              <span>{{ eq.name }}</span>
            </div>
          </div>
        </section>

        <!-- 步骤 -->
        <section v-if="steps.length" class="block instructions">
          <h2 class="block-title">
            <el-icon><List /></el-icon> {{ $t('kitchen.steps') }}
          </h2>
          <div class="step-list">
            <div v-for="(st, i) in steps" :key="i" class="step-item">
              <button
                type="button"
                class="step-num"
                :aria-label="$t('kitchen.guide.start') + ' ' + $t('kitchen.guide.step', { n: i + 1 })"
                @click="follow(i)"
              >
                {{ i + 1 }}
              </button>
              <div class="step-body glass">
                <div v-if="st.heat || st.timer_seconds || st.ingredients.length" class="step-guide">
                  <b v-if="st.heat">{{ $t('kitchen.guide.' + st.heat) }}</b>
                  <span v-for="(item, j) in st.ingredients" :key="j">{{ item.name }} {{ item.quantity }}{{ item.unit }}</span>
                  <el-button v-if="st.timer_seconds" text @click="follow(i)"
                    ><el-icon><Timer /></el-icon>{{ clockText(st.timer_seconds) }}</el-button
                  >
                </div>
                <p v-if="st.content" class="step-content">{{ st.content }}</p>
                <img
                  v-if="st.image_url"
                  :src="assetUrl(st.image_url)"
                  class="step-media step-image"
                  loading="lazy"
                  :alt="$t('kitchen.guide.stepImage', { n: i + 1 })"
                />
                <video
                  v-if="st.video_url"
                  :src="assetUrl(st.video_url)"
                  class="step-media step-video"
                  controls
                  preload="metadata"
                  playsinline
                />
                <audio
                  v-if="st.audio_url"
                  :src="assetUrl(st.audio_url)"
                  class="step-media"
                  controls
                  preload="none"
                  :aria-label="$t('kitchen.guide.audio')"
                />
              </div>
            </div>
          </div>
        </section>
      </div>
    </div>

    <el-empty v-if="!loading && !recipe" :description="$t('kitchen.notFound')" />
  </div>
</template>

<script setup>
import TouchBind from '@/components/TouchBind.vue'
import { defineAsyncComponent, computed, ref, onMounted, watch, onBeforeUnmount } from 'vue'
import { recipeRows, recipeStep, hasStep, asIngredient, clockText } from './recipeSteps'
import { assetUrl } from '@/utils/assetUrl'
const RecipeFollow = defineAsyncComponent(() => import('./RecipeFollow.vue'))
import { isNativeApp } from '@/utils/platform'
const KitchenTimer = defineAsyncComponent(() => import('./KitchenTimer.vue'))
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessageBox, ElMessage } from 'element-plus'
import { MoreFilled, User, Edit, Delete, Goods, Box, Cpu, List, Timer, VideoPlay } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import { trackDish } from './dishTasks'
import { createCookingHistory, clearedCooking, cookingRevision } from './recipeProgress'
import { kitchenApi, userPrefApi } from '@/api'
import { dictText } from '@/utils/dict'
import { useUserStore } from '@/stores/user'

const { t: $t } = useI18n()

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const recipe = ref(null)
const loading = ref(false)

const detail = ref(null)
const following = ref(null)
const tapAction = ref('')
let firstLoad = true
function closeGuide() {
  following.value = null
  tapAction.value = ''
}
function solo(event) {
  detail.value?.querySelectorAll('audio,video').forEach((el) => {
    if (el !== event?.target) el.pause()
  })
}
const saved = ref(null)
const restored = ref(null)
let historyStore
const account = computed(() => (userStore.isLoggedIn ? userStore.userInfo?.id : null))
const family = computed(() => userStore.userInfo?.familyId ?? 0)
function readProgress() {
  saved.value = historyStore?.read(steps.value.length, ingredients.value.length + equipment.value.length) ?? null
}
async function refreshProgress() {
  const store = historyStore
  if (!store) return
  if (document.hidden || following.value !== null) {
    await store.sync()
    return
  }
  readProgress()
  await store.sync()
  if (store === historyStore && following.value === null) {
    readProgress()
    trackDish(recipe.value, saved.value)
  }
}
function persist(state) {
  historyStore?.save(state)
  readProgress()
  trackDish(recipe.value, state)
}
function finish() {
  persist(clearedCooking)
  following.value = null
}
async function restart() {
  const store = historyStore
  try {
    await ElMessageBox.confirm($t('kitchen.guide.restartConfirm'), {
      type: 'warning',
      confirmButtonText: $t('kitchen.guide.restartCooking'),
    })
  } catch {
    return
  }
  if (store !== historyStore) return
  persist(clearedCooking)
  follow(0)
}
function follow(index) {
  restored.value = saved.value
  trackDish(recipe.value, saved.value)
  solo()
  following.value = index
}
const ingredients = computed(() => recipeRows(recipe.value?.ingredients).map(asIngredient))
const equipment = computed(() => recipeRows(recipe.value?.equipment))
const steps = computed(() => recipeRows(recipe.value?.steps).map(recipeStep).filter(hasStep))

const canEdit = computed(() => {
  if (!recipe.value || !userStore.isLoggedIn) return false
  return userStore.isOwner || recipe.value.authorId === userStore.userInfo?.id
})

const load = async () => {
  loading.value = true
  try {
    recipe.value = await kitchenApi.detail(route.params.id)
  } catch (e) {
    recipe.value = null
  }
  loading.value = false
}

const onDelete = async () => {
  try {
    await ElMessageBox.confirm($t('kitchen.deleteConfirm'), { type: 'warning', closeOnClickModal: true })
    await kitchenApi.remove(recipe.value.id)
    ElMessage.success($t('common.deleted'))
    router.push('/kitchen')
  } catch (e) {}
}

watch(
  [recipe, account, family],
  ([r, uid, f]) => {
    following.value = null
    saved.value = null
    historyStore = undefined
    if (!r || uid === undefined) return
    historyStore = createCookingHistory({
      uid,
      key: f + '.' + r.id,
      rev: cookingRevision(r),
      api: userPrefApi,
      current: () => account.value === uid && family.value === f,
    })
    const intent = firstLoad ? route.query.tap : null
    firstLoad = false
    const store = historyStore
    refreshProgress().then(() => {
      if (
        store !== historyStore ||
        following.value !== null ||
        !steps.value.length ||
        document.hidden ||
        route.path !== '/kitchen/recipe/' + r.id
      )
        return
      if (intent === 'COOK') {
        tapAction.value = 'COOK'
        follow(saved.value?.step ?? 0)
      } else if (intent === 'LESSON') {
        const clip = steps.value.findIndex((row) => row.video_url)
        if (clip < 0) ElMessage.info($t('touch.noLesson'))
        else {
          tapAction.value = 'LESSON'
          follow(clip)
        }
      }
    })
  },
  { flush: 'sync' },
)
onMounted(() => {
  load()
  document.addEventListener('visibilitychange', refreshProgress)
  window.addEventListener('online', refreshProgress)
})
onBeforeUnmount(() => {
  historyStore = undefined
  document.removeEventListener('visibilitychange', refreshProgress)
  window.removeEventListener('online', refreshProgress)
})
</script>

<style scoped>
.recipe-header {
  display: flex;
  gap: 24px;
  margin: 6px 0 20px;
}

.recipe-header {
  container-type: inline-size;
}
.recipe-summary,
.recipe-controls {
  min-width: 0;
}
@container (min-width:600px) {
  .no-cover .info {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 24px;
  }
  .no-cover .recipe-summary {
    flex: 1;
  }
  .no-cover .recipe-title h1 {
    flex: 0 1 auto;
  }
  .no-cover .recipe-controls {
    flex: 0 1 270px;
  }
  .no-cover .recipe-controls .start {
    margin-block-start: 0;
  }
  .no-cover .recipe-controls :deep(.el-button) {
    flex: 1 1 auto;
  }
}
.cover-wrap {
  flex: 0 0 280px;
}
.cover {
  width: 100%;
  height: 220px;
  object-fit: cover;
  border-radius: 16px;
}
.recipe-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.recipe-title .name {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
  margin: 0;
}
.recipe-title .manage-recipe.el-button {
  width: 44px;
  height: 44px;
  font-size: 20px;
}
.danger-action {
  color: var(--el-color-danger);
}

.info {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.name {
  font-size: 28px;
  font-weight: 600;
  margin: 0 0 12px;
  color: var(--color-text);
}
.meta-row {
  display: flex;
  gap: 5px 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.meta-item {
  font-size: 14px;
  color: var(--color-text-secondary);
}
.meta-label {
  color: var(--color-text-secondary);
  margin-right: 4px;
}
.desc {
  font-size: 14px;
  color: var(--color-text-secondary);
  line-height: 1.6;
  margin: 0 0 12px;
}
.author {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
  margin-bottom: 12px;
}
.start {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 14px 0 6px;
}
.start .el-button--primary {
  min-width: 160px;
  min-height: 50px;
  gap: 6px;
  font-size: 17px;
}
.actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.mobile-layout.has-tabbar .recipe-header .actions :deep(.el-button) {
  min-height: 44px;
}
.actions :deep(.el-button),
.start :deep(.el-button) {
  height: auto;
  min-height: 44px;
  padding: 8px 12px;
  margin: 0;
  white-space: normal;
  line-height: 1.35;
}
.actions :deep(.el-button > span),
.start :deep(.el-button > span) {
  gap: 6px;
}
.start :deep(.el-button.el-button--primary) {
  min-height: 50px;
}
@media (max-width: 700px) {
  .name {
    font-size: 23px;
  }
  .actions :deep(.el-button) {
    flex: 1 1 auto;
  }
}

@media (min-width: 860px) and (orientation: landscape) and (pointer: coarse) {
  .sections:has(.block:not(.instructions)) {
    display: grid;
    grid-template-columns: minmax(220px, 1fr) minmax(0, 1.65fr);
    gap: 0 24px;
    align-items: start;
  }
  .instructions {
    grid-column: 2;
    grid-row: 1 / span 3;
  }
}
.sections {
  margin-top: 16px;
}
.block {
  margin-bottom: 32px;
}
.block-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 18px;
  font-weight: 600;
  margin: 0 0 14px;
  color: var(--color-text);
}

.ingredient-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 10px;
}
.ingredient-item {
  display: flex;
  justify-content: space-between;
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 14px;
  background: var(--el-bg-color, rgba(255, 255, 255, 0.6));
  backdrop-filter: blur(12px);
  border: 1px solid rgba(255, 255, 255, 0.15);
}
.ing-name {
  color: var(--color-text);
  font-weight: 500;
}
.ing-qty {
  color: var(--color-text-secondary);
}

.equipment-list {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}
.equipment-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 10px;
  font-size: 14px;
  background: var(--el-bg-color, rgba(255, 255, 255, 0.6));
  backdrop-filter: blur(12px);
  border: 1px solid rgba(255, 255, 255, 0.15);
}

.step-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.step-item {
  display: flex;
  gap: 14px;
}
.step-num {
  border: none;
  cursor: pointer;
  flex: 0 0 44px;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--el-color-primary, #409eff);
  color: var(--color-brand-text);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 14px;
}
.step-guide {
  display: flex;
  align-items: center;
  gap: 7px 14px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  color: var(--leaf-ink);
  font-weight: 550;
  overflow-wrap: anywhere;
}
.step-guide b {
  color: var(--color-accent);
}
.step-guide .el-button {
  font-variant-numeric: tabular-nums;
  gap: 6px;
}
.step-body {
  flex: 1;
  min-width: 0;
  padding: 14px 18px;
  border-radius: 12px;
  background: var(--el-bg-color, rgba(255, 255, 255, 0.6));
  backdrop-filter: blur(12px);
  border: 1px solid rgba(255, 255, 255, 0.15);
}
.step-content {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin: 0 0 10px;
  font-size: 17px;
  line-height: 1.6;
  color: var(--color-text);
}
.step-media {
  max-width: 100%;
  border-radius: 8px;
  display: block;
  margin-top: 8px;
}
.step-image {
  max-height: 400px;
  object-fit: cover;
}
.step-video {
  max-height: 400px;
}

.glass {
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

@media (max-width: 700px) {
  .recipe-header {
    flex-direction: column;
  }
  .cover-wrap {
    flex: 0 0 auto;
  }
  .cover {
    height: 170px;
  }
  .recipe-header {
    gap: 12px;
  }
  .step-item {
    gap: 6px;
  }
  .step-body {
    padding: 12px;
  }
  .start .el-button--primary {
    flex: 1;
  }
  .step-media {
    width: 100%;
  }
  .step-image {
    object-fit: contain;
  }
}

html.dark:not(.warm-paper-page) .ingredient-item,
html.dark:not(.warm-paper-page) .equipment-item,
html.dark:not(.warm-paper-page) .step-body {
  background: rgba(40, 44, 52, 0.6);
  border-color: rgba(255, 255, 255, 0.08);
}

html.warm-paper-page .recipe-header {
  padding: clamp(12px, 2vw, 20px);
  border-radius: 14px;
  background-color: var(--color-card);
}
html.warm-paper-page .glass {
  background-color: var(--color-card);
  border-color: var(--color-border);
  backdrop-filter: none;
}
</style>
