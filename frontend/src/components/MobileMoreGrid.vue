<template>
  <div class="mobile-more">
    <div class="more-section paper-surface" v-for="(g, gi) in groups" :key="g.category">
      <div class="more-section-title" :data-ornament="ornaments?.get(g)">{{ g.label }}</div>
      <div class="more-grid" @keydown="moveListFocus($event, '.more-item', true)">
        <div
          v-a11y-click
          v-for="(m, mi) in g.items"
          :key="m.code"
          class="more-item anim-rise"
          :style="{ '--i': Math.min(gi * 8 + mi, 12) }"
          @click="navigate(m.path)"
        >
          <span class="more-icon">
            <svg v-if="m.code === 'settings'" viewBox="0 0 24 24" width="24" height="24" fill="currentColor">
              <path
                d="M12 2L9.5 4.5L6 4L5 7.5L2 9.5L3.5 13L2 16.5L5 18.5L6 22L9.5 21.5L12 24L14.5 21.5L18 22L19 18.5L22 16.5L20.5 13L22 9.5L19 7.5L18 4L14.5 4.5L12 2ZM12 16A4 4 0 1 1 12 8A4 4 0 0 1 12 16Z"
              />
            </svg>
            <svg v-else-if="m.code === 'ops'" viewBox="0 0 24 24" width="24" height="24" fill="currentColor">
              <path d="M3 4H21V16H3V4ZM5 6V14H19V6H5ZM2 18H22V20H2V18Z" />
            </svg>
            <el-icon v-else><component :is="iconComp(m.code)" /></el-icon>
          </span>
          <span class="more-label">{{ m.title }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { moveListFocus } from '@/utils/listNavigation'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { iconComp, buildNavGroups } from '@/utils/navModules'
import { useDisplayMode } from '@/composables/useDisplayMode'
import { useWarmOrnaments } from '@/composables/useWarmOrnaments'
import { isFeatureVisibleNow } from '@/composables/useFeatureGates'

const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()
const { isChild } = useDisplayMode()

const groups = computed(() =>
  buildNavGroups(appStore.modules, {
    hasOps: userStore.isOps || userStore.isOwner,
    child: isChild.value,
    isVisible: isFeatureVisibleNow,
  }),
)

const ornaments = useWarmOrnaments(groups, 'more')
const navigate = (path) => router.push(path)
</script>

<style scoped>
.mobile-more {
  padding: 12px var(--phone-gutter, 12px);
}

.more-section {
  margin-bottom: 24px;
}
html.warm-paper-page .more-section {
  padding: 14px 10px 16px;
  background-color: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 14px;
}
.more-section-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-secondary, #888);
  margin-bottom: 12px;
  padding-left: 4px;
}
html.dark .more-section-title {
  color: var(--color-text-secondary);
}

.more-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px 8px;
}

.more-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  transition: transform 0.18s var(--ease-soft);
}
.more-item:active {
  opacity: 0.72;
  transform: scale(0.94);
}

.more-icon {
  width: 52px;
  height: 52px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(184, 140, 110, 0.08);
  color: var(--color-primary, var(--color-brand));
  font-size: 24px;
  transition:
    transform 0.2s var(--ease-spring),
    background 0.2s ease;
}
.more-item:active .more-icon {
  transform: scale(0.92);
}
html.dark .more-icon {
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
}

.more-label {
  font-size: 0.8125rem;
  max-width: 100%;
  line-height: 1.4;
  overflow-wrap: anywhere;
  color: var(--color-text-primary, #333);
  text-align: center;
  white-space: normal;
}
html.dark .more-label {
  color: #e8dcc8;
}
@media (max-width: 350px) {
  .more-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
