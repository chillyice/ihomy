<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('kitchen.title') }]" />

    <DishTaskList />
    <PageToolbar v-if="userStore.isLoggedIn">
      <div class="tb-right kitchen-tools">
        <button
          v-if="['OWNER', 'MEMBER', 'CHILD'].includes(userStore.userInfo?.role)"
          class="meal-entry"
          @click="$router.push('/kitchen/meal')"
        >
          <el-icon><Calendar /></el-icon>{{ $t('kitchen.guide.mealGo') }}
        </button>
        <button @click="$router.push('/kitchen/ingredients')">
          <el-icon><Bowl /></el-icon>{{ $t('kitchen.guide.pantry') }}
        </button>
        <button @click="$router.push('/kitchen/recipe/new')">
          <el-icon><Plus /></el-icon>{{ $t('kitchen.addRecipe') }}
        </button>
      </div>
    </PageToolbar>
    <KitchenTimer v-if="isNativeApp() && userStore.isLoggedIn" />

    <div v-loading="loading">
      <!-- 今日推荐 -->
      <section v-if="recommend.length" class="recommend-section">
        <h2 class="section-title">
          <el-icon><Sunny /></el-icon>
          {{ $t('kitchen.todayRecommend') }}
        </h2>
        <div class="recommend-row">
          <div v-a11y-click v-for="r in recommend" :key="r.id" class="recommend-card card" @click="goDetail(r.id)">
            <img v-if="r.coverImage" :src="r.coverImage" :alt="r.name" class="recommend-img" />
            <div v-else class="recommend-img recommend-img-empty">
              <el-icon><Bowl /></el-icon>
            </div>
            <div class="recommend-name paper-surface">{{ r.name }}</div>
          </div>
        </div>
      </section>

      <!-- 按类别分组的菜单 -->
      <section v-for="g in groups" :key="g.category" class="menu-section">
        <h2 class="section-title">
          <span class="title-tag">{{ dictText($t, 'recipe_category', g.category) }}</span>
          <span class="title-count">{{ g.items.length }}</span>
        </h2>
        <div class="menu-grid">
          <div
            v-a11y-click
            v-for="r in g.items"
            :key="r.id"
            class="menu-card card"
            :style="{ '--card-h': cardHeight(r) }"
            @click="goDetail(r.id)"
          >
            <img v-if="r.coverImage" :src="r.coverImage" :alt="r.name" class="menu-img" loading="lazy" />
            <div v-else class="menu-img menu-img-empty">
              <el-icon><Bowl /></el-icon>
            </div>
            <div class="menu-info paper-surface">
              <div class="menu-name">{{ r.name }}</div>
              <div class="menu-meta">
                <span v-if="r.cuisine" class="meta-tag">{{ dictText($t, 'recipe_cuisine', r.cuisine) }}</span>
                <span v-if="r.flavor" class="meta-tag meta-flavor">{{ dictText($t, 'recipe_flavor', r.flavor) }}</span>
              </div>
              <div v-if="r.authorName" class="menu-author">{{ r.authorName }}</div>
            </div>
          </div>
        </div>
      </section>

      <el-empty v-if="!groups.length && !recommend.length" :description="$t('kitchen.empty')" />
    </div>
  </div>
</template>

<script setup>
import { defineAsyncComponent } from 'vue'
import DishTaskList from './DishTaskList.vue'
import { isNativeApp } from '@/utils/platform'
const KitchenTimer = defineAsyncComponent(() => import('./KitchenTimer.vue'))
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Sunny, Bowl, Calendar } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { kitchenApi } from '@/api'
import { dictText } from '@/utils/dict'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
const groups = ref([])
const recommend = ref([])
const loading = ref(false)

const cardHeight = (r) => {
  return r.coverImage ? 260 + (r.id % 3) * 20 + 'px' : '164px'
}

const goDetail = (id) => router.push(`/kitchen/recipe/${id}`)

const loadMenu = async () => {
  loading.value = true
  try {
    const data = await kitchenApi.menu()
    groups.value = data.groups || []
    recommend.value = data.todayRecommend || []
  } finally {
    loading.value = false
  }
}

onMounted(loadMenu)
</script>

<style scoped>
.mobile-layout.has-tabbar .page-toolbar > .kitchen-tools.tb-right {
  flex: 1 1 100%;
  width: 100%;
  min-width: 0;
  white-space: normal;
}
.kitchen-tools.tb-right {
  display: grid;
  width: 100%;
  grid-auto-flow: column;
  grid-auto-columns: minmax(0, 1fr);
  gap: 8px;
}
.kitchen-tools button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-height: 46px;
  padding: 8px 4px;
  border-radius: 12px;
  border: 1px solid var(--color-border);
  color: var(--color-text);
  background: var(--el-bg-color);
  font: inherit;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.3;
  cursor: pointer;
  white-space: normal;
  overflow-wrap: anywhere;
}
.kitchen-tools .meal-entry {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-7);
}
.kitchen-tools button:hover,
.kitchen-tools button:focus-visible {
  border-color: var(--el-color-primary);
}
.kitchen-tools .el-icon {
  font-size: 19px;
  flex: none;
}
@media (max-width: 600px) {
  .kitchen-tools button {
    flex-direction: column;
    gap: 4px;
    font-size: 14px;
  }
  .kitchen-tools.tb-right {
    gap: 6px;
  }
}

.section-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 20px;
  font-weight: 600;
  margin: 20px 0 12px;
  color: var(--color-text);
}

.title-tag {
  display: inline-block;
  padding: 4px 14px;
  border-radius: 14px;
  background: var(--el-color-primary-light-9, #ecf5ff);
  color: var(--el-color-primary, #409eff);
}

.title-count {
  font-size: 14px;
  color: var(--color-text-secondary);
  font-weight: normal;
}

.recommend-row {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
}

.recommend-card {
  flex: 1 1 200px;
  min-width: 200px;
  max-width: 280px;
  padding: 0;
  overflow: hidden;
  cursor: pointer;
}
.recommend-card:hover {
  transform: translateY(-4px);
}
.recommend-img {
  width: 100%;
  height: 140px;
  object-fit: cover;
  display: block;
}
.recommend-img-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 40px;
  color: var(--el-color-primary-light-5, #a0cfff);
  background: var(--el-fill-color-light, #f5f7fa);
}
.recommend-name {
  padding: 10px 14px;
  font-size: 15px;
  font-weight: 500;
  text-align: center;
  color: var(--color-text);
}

.menu-grid {
  columns: 5 220px;
  column-gap: 16px;
}

.menu-card {
  break-inside: avoid;
  margin-bottom: 16px;
  padding: 0;
  overflow: hidden;
  cursor: pointer;
  height: var(--card-h, 240px);
  display: flex;
  flex-direction: column;
}
.menu-card:hover {
  transform: translateY(-4px);
}
.menu-img {
  width: 100%;
  flex: 1;
  object-fit: cover;
  display: block;
  min-height: 0;
}
.menu-img-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48px;
  color: var(--el-color-primary-light-5, #a0cfff);
  background: var(--el-fill-color-light, #f5f7fa);
}
.menu-info {
  padding: 10px 12px;
  background: var(--el-bg-color, rgba(255, 255, 255, 0.85));
}
.menu-name {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 4px;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.menu-meta {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 4px;
}
.meta-tag {
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 8px;
  background: var(--el-fill-color, #f0f2f5);
  color: var(--color-text-secondary);
}
.meta-flavor {
  background: var(--el-color-warning-light-9, #fdf6ec);
  color: var(--color-warning);
}
.menu-author {
  font-size: 12px;
  color: var(--color-text-secondary);
}

@media (max-width: 1200px) {
  .menu-grid {
    columns: 4 200px;
  }
}
@media (max-width: 900px) {
  .menu-grid {
    columns: 3 180px;
  }
  .recommend-card {
    max-width: 200px;
  }
}
@media (max-width: 600px) {
  .menu-grid {
    columns: 2 130px;
    column-gap: 12px;
  }
  .menu-card {
    margin-bottom: 12px;
  }
  .recommend-row {
    gap: 12px;
  }
  .recommend-img {
    height: 108px;
  }
  .recommend-card {
    flex: 1 1 140px;
    min-width: 140px;
  }
}

html.dark:not(.warm-paper-page) .menu-info {
  background: rgba(40, 44, 52, 0.85);
}
</style>
