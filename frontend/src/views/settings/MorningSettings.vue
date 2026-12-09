<!-- 每日早安设置(所有客户端「外观与显示」里):只留总开关 + 编辑入口。
     开关之外的配置(问候语/显示组件/组件大小/动效/预览)都收进编辑弹窗,
     偏好只存本机 localStorage(utils/morning.js),改动即落盘,没有保存按钮。 -->
<template>
  <div class="card settings-card mo-settings">
    <div class="section-label">{{ $t('morning.settingsTitle') }}</div>

    <el-form label-position="top" class="settings-form">
      <el-form-item>
        <div class="setting-row">
          <el-switch v-model="prefs.enabled" @change="persist" />
          <span class="setting-label">{{ $t('morning.enable') }}</span>
        </div>
        <div class="share-tip">{{ $t(themeStore.theme === 'window' ? 'windowDisplay.welcomeHint' : 'morning.enableHint') }}</div>
      </el-form-item>

      <el-form-item v-if="prefs.enabled">
        <el-button @click="editorVisible = true">{{ $t('morning.editEntry') }}</el-button>
      </el-form-item>
    </el-form>
  </div>

  <!-- 编辑早安页:显示什么组件 / 显示什么内容 / 组件大小,附场景预览 -->
  <el-dialog v-model="editorVisible" :title="$t('morning.editorTitle')" class="dialog-md" append-to-body @closed="afterEditorClose">
    <el-form label-position="top" class="settings-form">
      <el-form-item :label="$t('morning.greetingLabel')">
        <el-input
          v-model="prefs.greeting"
          maxlength="60"
          show-word-limit
          clearable
          :placeholder="$t('morning.greetingPlaceholder')"
          @change="persist"
        />
      </el-form-item>

      <el-form-item :label="$t('morning.cards')">
        <div class="mo-card-list">
          <div v-for="card in MORNING_CARDS" :key="card" class="mo-card-row">
            <el-checkbox v-model="prefs.cards[card]" @change="persist">{{ $t(CARD_LABELS[card]) }}</el-checkbox>
            <el-radio-group
              v-if="MORNING_SIZED_CARDS.includes(card)"
              v-model="prefs.sizes[card]"
              :aria-label="[$t(CARD_LABELS[card]), $t('morning.cardSize')].join(' · ')"
              :disabled="!prefs.cards[card]"
              size="small"
              @change="persist"
            >
              <el-radio-button v-for="s in MORNING_CARD_SIZES" :key="s" :value="s">
                {{ $t(`morning.size${s.charAt(0).toUpperCase() + s.slice(1)}`) }}
              </el-radio-button>
            </el-radio-group>
          </div>
        </div>
      </el-form-item>

      <el-form-item>
        <div class="setting-row">
          <el-switch v-model="prefs.animation" @change="persist" />
          <span class="setting-label">{{ $t('morning.animation') }}</span>
        </div>
      </el-form-item>

      <el-form-item :label="$t('morning.previewScene')">
        <div class="setting-row mo-scene-row">
          <el-select v-model="sceneCondition" class="mo-scene-select">
            <el-option :label="$t('morning.sceneLive')" value="live" />
            <el-option v-for="c in MORNING_SCENES" :key="c" :label="$t(MORNING_SCENE_LABELS[c])" :value="c" />
          </el-select>
          <el-radio-group v-model="scenePeriod">
            <el-radio-button value="live">{{ $t('morning.periodLive') }}</el-radio-button>
            <el-radio-button value="day">{{ $t('morning.periodDay') }}</el-radio-button>
            <el-radio-button value="night">{{ $t('morning.periodNight') }}</el-radio-button>
          </el-radio-group>
        </div>
        <div class="mo-preview-row">
          <el-button type="primary" plain @click="onPreview">{{ $t('morning.preview') }}</el-button>
          <span class="share-tip">{{ $t('morning.previewHint') }}</span>
        </div>
      </el-form-item>
    </el-form>
  </el-dialog>
</template>

<script setup>
import { useThemeStore } from '@/stores/theme'
import { reactive, ref } from 'vue'
import {
  loadPrefs,
  MORNING_CARDS,
  MORNING_CARD_SIZES,
  MORNING_SCENES,
  MORNING_SCENE_LABELS,
  MORNING_SIZED_CARDS,
  requestPreview,
  savePrefs,
  setPreviewScene,
} from '@/utils/morning'

const CARD_LABELS = {
  greeting: 'morning.cardGreeting',
  date: 'morning.cardDate',
  todo: 'morning.cardTodo',
  weather: 'morning.cardWeather',
}

const prefs = reactive(loadPrefs())
const editorVisible = ref(false)

// 预览场景只存在本页内存里:一是调视觉用的,二是不该悄悄改掉真实天气
const sceneCondition = ref('live')
const scenePeriod = ref('live')

const persist = () => {
  savePrefs({
    enabled: prefs.enabled,
    greeting: prefs.greeting,
    animation: prefs.animation,
    cards: { ...prefs.cards },
    sizes: { ...prefs.sizes },
  })
}

const themeStore = useThemeStore()
let previewAfterClose = false
const afterEditorClose = () => {
  if (!previewAfterClose) return
  previewAfterClose = false
  requestPreview()
}
const onPreview = () => {
  persist()
  // 选了「跟随实况」就不覆盖;时段选白天/夜间才覆盖昼夜
  const condition = sceneCondition.value === 'live' ? '' : sceneCondition.value
  const night = scenePeriod.value === 'live' ? null : scenePeriod.value === 'night'
  setPreviewScene(condition, night)
  previewAfterClose = true
  editorVisible.value = false
}
</script>

<style scoped>
/* 外观与显示的每张设置卡统一 24px 底距,组与组之间不再贴在一起 */
.mo-settings {
  margin-bottom: 24px;
}

/* 控件行:开关/下拉/分段按钮统一水平排列,窄屏自动换行 */
.setting-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.setting-label {
  font-size: 14px;
  font-weight: 500;
  color: var(--color-text);
}

.mo-card-list {
  width: 100%;
  container-type: inline-size;
}
.mo-card-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding: 5px 0;
}
.mo-card-row + .mo-card-row {
  border-top: 1px solid var(--color-border);
}
.mo-card-row .el-checkbox {
  margin: 0;
}
.mo-scene-row,
.mo-preview-row {
  display: flex;
  width: 100%;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}
.mo-scene-select {
  flex: 1 1 150px;
}
.mo-preview-row {
  margin-top: 12px;
}
.mo-preview-row .share-tip {
  flex: 1 1 180px;
}
@container (max-width: 310px) {
  .mo-card-row {
    flex-direction: column;
    align-items: flex-start;
  }
}

.settings-form .el-form-item {
  margin-bottom: 16px;
  padding: 6px 0;
}

@media (max-width: 480px) {
  .mo-scene-select {
    flex-basis: 100%;
  }
}
</style>
