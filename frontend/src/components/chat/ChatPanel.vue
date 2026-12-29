<!-- 聊天面板:左侧聊天对象列(可拖动改宽 / 可收起)+ 会话头 + 消息区 + 输入区 + 连接提示,
      /chat 页与全局浮窗(ChatFloat)共用。数据与连接都在 stores/chat.js,这里只组装 -->
<template>
  <div class="chat-panel">
    <div ref="bodyEl" class="chat-panel-body">
      <div v-if="!singlePane" class="rail-slot" :class="{ open: railOpen }" :style="railStyle" :inert="!railOpen">
        <ChatContactRail v-if="railMounted" :key="familyScope" :narrow="railNarrow" @select="emit('select')" />
        <!-- 对象列宽度拖拽把手:最小缩到只剩头像,收起/展开仍走会话头那个按钮 -->
        <div
          class="rail-resizer"
          role="separator"
          aria-orientation="vertical"
          :title="$t('chat.rail.resize')"
          @pointerdown="onRailResizeStart"
        ></div>
      </div>
      <div class="chat-main">
        <div class="chat-main-head paper-heading" :class="{ 'single-pane': singlePane }">
          <button v-if="singlePane" type="button" class="head-back head-contacts" @click="emit('contacts')">
            <el-icon :size="14"><ArrowLeft /></el-icon>
            {{ $t('windowTools.contacts') }}
          </button>
          <button
            v-else
            type="button"
            class="head-toggle"
            :aria-expanded="railOpen"
            :title="railOpen ? $t('chat.rail.collapse') : $t('chat.rail.expand')"
            :aria-label="railOpen ? $t('chat.rail.collapse') : $t('chat.rail.expand')"
            @click="toggleRail"
          >
            <el-icon :size="16"><Expand v-if="!railOpen" /><Fold v-else /></el-icon>
          </button>
          <span class="head-title"
            >{{ conversationTitle
            }}<template v-if="theme.theme === 'window' && assistant.active && chatStore.ownFamily.name">
              · {{ chatStore.ownFamily.name }}</template
            ></span
          >
          <span v-if="theme.theme === 'window'" class="recipient-kind">{{ $t('windowTools.' + recipientKind) }}</span>
          <button v-if="chatStore.activeKey != null && !singlePane" type="button" class="head-back" @click="returnHomeChat">
            {{ $t('chat.rail.backFamily') }}
          </button>
          <!-- 连接状态挂在会话头(框体)上:圆点+短文案,不占消息区之外的独立一行 -->
          <span v-if="assistant.active" class="conn-chip" :class="assistant.status?.available ? 'ok' : 'bad'">
            <span class="conn-dot" aria-hidden="true"></span>
            {{ $t(assistant.status?.available ? 'chat.assistant.ready' : 'chat.assistant.unavailable') }}
          </span>
          <span v-else class="conn-chip" :class="connected ? 'ok' : 'bad'">
            <span class="conn-dot" aria-hidden="true"></span>
            {{ connected ? $t('chat.connected') : connecting ? $t('chat.connecting') : $t('chat.reconnecting') }}
          </span>
        </div>
        <AssistantConversation v-if="assistant.active" />
        <template v-else>
          <ChatMessages />
          <ChatComposer :key="chatStore.draftKey" />
        </template>
      </div>
    </div>
  </div>
</template>

<script setup>
// 组装层:对象列收起/展开与宽度(都记本机)、会话标题;消息滚动/发送逻辑分别在 ChatMessages/ChatComposer
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowLeft, Expand, Fold } from '@element-plus/icons-vue'
import { useChatStore } from '@/stores/chat'
import { useAssistantStore } from '@/stores/assistant'
import { useThemeStore } from '@/stores/theme'
import { useUserStore } from '@/stores/user'
import { familyApi } from '@/api'
import { useDevice } from '@/composables/useDevice'
import { SOCKET_STATUS } from '@/composables/useChatSocket'
import ChatContactRail from '@/components/chat/ChatContactRail.vue'
import ChatMessages from '@/components/chat/ChatMessages.vue'
import ChatComposer from '@/components/chat/ChatComposer.vue'

const RAIL_KEY = 'ihomy:chat:rail:v1'
const RAIL_W_KEY = 'ihomy:chat:rail:w:v1'
/** 对象列宽度:最小只剩头像(24px 头像 + 左右内边距),再窄就没意义了 */
const RAIL_MIN = 40
const RAIL_MAX = 280
/** 窄于这个宽度就只留头像,隐藏名字/角标文字 */
const RAIL_NARROW = 104

defineProps({ singlePane: Boolean })
const emit = defineEmits(['contacts', 'select'])
const { t } = useI18n()
const user = useUserStore()
const familyScope = computed(() => [user.userInfo?.id, user.userInfo?.familyId].join('/'))
const chatStore = useChatStore()
function returnHomeChat() {
  chatStore.closeDm()
  emit('select')
}
const assistant = useAssistantStore()
const theme = useThemeStore()
const recipientKind = computed(() =>
  assistant.active ? 'privateChat' : chatStore.activePeer != null ? 'direct' : chatStore.activeRoomId != null ? 'circleChat' : 'familyChat',
)
const AssistantConversation = defineAsyncComponent(() => import('./AssistantConversation.vue'))
const { isMobile } = useDevice()
const connected = computed(() => chatStore.socketStatus === SOCKET_STATUS.OPEN)
const connecting = computed(() => chatStore.socketStatus === SOCKET_STATUS.CONNECTING)

const railOpen = ref(true)
try {
  railOpen.value = localStorage.getItem(RAIL_KEY) !== '0'
} catch {}

const bodyEl = ref(null)
const defaultRailWidth = isMobile.value ? 132 : 168
/** 允许的上限:消息区至少留 200px(按聊天面板自身宽度算,浮窗只有 360 宽) */
const railMaxWidth = () => {
  const total = bodyEl.value?.clientWidth || window.innerWidth
  return Math.max(RAIL_MIN, Math.min(RAIL_MAX, total - 200))
}
const railWidth = ref(defaultRailWidth)
try {
  const saved = Number(localStorage.getItem(RAIL_W_KEY))
  if (Number.isFinite(saved) && saved > 0) {
    railWidth.value = Math.max(RAIL_MIN, Math.min(RAIL_MAX, saved))
  }
} catch {}

// 面板宽度是会变的(浮窗可缩放、手机抽屉):挂载后与尺寸变化时都把对象列夹回可用范围
let railObserver = null
onMounted(() => {
  const clamp = () => {
    railWidth.value = Math.max(RAIL_MIN, Math.min(railMaxWidth(), railWidth.value))
  }
  clamp()
  if (typeof ResizeObserver !== 'undefined' && bodyEl.value) {
    railObserver = new ResizeObserver(clamp)
    railObserver.observe(bodyEl.value)
  }
})

const railMounted = ref(railOpen.value)
const railStyle = computed(() => ({ '--rail-width': `${Math.round(railWidth.value)}px` }))
const railNarrow = computed(() => railWidth.value < RAIL_NARROW)

const toggleRail = () => {
  railMounted.value = true
  railOpen.value = !railOpen.value
}
watch(railOpen, (v) => {
  try {
    localStorage.setItem(RAIL_KEY, v ? '1' : '0')
  } catch {}
})

// ---------- 对象列拖宽(指针事件,触屏也吃;松手才落盘) ----------
let railDrag = null
const detachRailDrag = () => {
  window.removeEventListener('pointermove', onRailResizeMove)
  window.removeEventListener('pointerup', onRailResizeEnd)
  window.removeEventListener('pointercancel', onRailResizeEnd)
  railDrag = null
}
const onRailResizeMove = (e) => {
  if (!railDrag || e.pointerId !== railDrag.id) return
  railWidth.value = Math.max(RAIL_MIN, Math.min(railMaxWidth(), railDrag.width + (e.clientX - railDrag.x)))
}
const onRailResizeEnd = (e) => {
  if (!railDrag || e.pointerId !== railDrag.id) return
  detachRailDrag()
  try {
    localStorage.setItem(RAIL_W_KEY, String(Math.round(railWidth.value)))
  } catch {}
}
const onRailResizeStart = (e) => {
  if (e.isPrimary === false || e.button !== 0) return
  railDrag = { id: e.pointerId, x: e.clientX, width: railWidth.value }
  window.addEventListener('pointermove', onRailResizeMove)
  window.addEventListener('pointerup', onRailResizeEnd)
  window.addEventListener('pointercancel', onRailResizeEnd)
  e.preventDefault()
}
onBeforeUnmount(() => {
  detachRailDrag()
  railObserver?.disconnect()
  railObserver = null
})

// 会话标题:本家聊天室(显示本家家庭名) / 亲友圈家庭房间名 / 私聊对方名(打开会话时由对象列传入 store)
const conversationTitle = computed(() => {
  if (assistant.active) return t('chat.assistant.title')
  if (chatStore.activePeer != null) {
    return chatStore.activePeerName || t('chat.dm.fallbackTitle', { id: chatStore.activePeer })
  }
  if (chatStore.activeRoomId != null) return chatStore.activeRoomName || t('chat.roomTitle')
  return chatStore.ownFamily.name || t('chat.roomTitle')
})

// 对象列收起时它不会加载本家资料:标题缺家庭名就补一次(幂等,有名字就不拉)
watch(
  familyScope,
  (scope) => {
    if (chatStore.ownFamily.name || !user.userInfo?.familyId) return
    familyApi
      .get()
      .then((f) => {
        if (scope === familyScope.value && f?.name) chatStore.ownFamily = { name: f.name, coverImage: f.coverImage || '' }
      })
      .catch(() => {})
  },
  { immediate: true },
)
</script>

<style scoped>
.recipient-kind {
  color: var(--color-brand);
  font-size: 12px;
  font-weight: 600;
}
.chat-panel {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}
.chat-panel-body {
  display: flex;
  flex: 1;
  min-height: 0;
}
.rail-slot {
  display: flex;
  flex: none;
  width: 0;
  overflow: clip;
}
.rail-slot.open {
  width: calc(var(--rail-visible-width, var(--rail-width)) + 14px);
}
.rail-slot > .chat-rail {
  width: var(--rail-visible-width, var(--rail-width));
}
.rail-slot > .rail-resizer {
  margin-left: 2px;
}
@media (any-pointer: coarse), (max-width: 768px) {
  /* 仅头像时右侧还要放 1px 内边距与 1px 分隔线。保留鼠标端保存的宽度。 */
  .rail-slot {
    --rail-visible-width: max(46px, var(--rail-width));
  }
  .rail-slot :deep(.rail-item),
  .head-toggle,
  .head-back {
    min-height: 44px;
    min-width: 44px;
  }
  .head-toggle,
  .head-back {
    justify-content: center;
  }
}
@media (max-width: 768px) and (prefers-reduced-motion: no-preference) {
  .rail-slot {
    transition: width var(--dur-fast) ease-out;
  }
  .rail-slot:has(.rail-resizer:active) {
    transition: none;
  }
}
.chat-main {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  min-height: 0;
}
.rail-resizer {
  position: relative;
  flex: none;
  width: 8px;
  margin: 0 -4px;
  cursor: col-resize;
  touch-action: none; /* 拖拽把手:触屏不被页面滚动抢走 */
  border-radius: 4px;
  background: transparent;
  transition: background var(--dur-fast) ease;
}
/* 把手视觉:骑在分隔线上的一粒圆点(热区仍是 8px 全高,圆点恰好压住分隔线) */
.rail-resizer::before {
  content: '';
  position: absolute;
  left: 50%;
  top: 50%;
  width: 4px;
  height: 34px;
  transform: translate(-50%, -50%);
  border-radius: 999px;
  background: var(--color-border);
  transition:
    background var(--dur-fast) ease,
    height var(--dur-fast) ease;
}
.rail-resizer:hover {
  background: rgba(var(--color-brand-rgb), 0.18);
}
.rail-resizer:hover::before {
  height: 48px;
  background: var(--color-brand-text);
}
.chat-main-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 2px 0 8px;
  border-bottom: 1px solid var(--color-border);
  flex: none;
}
.head-toggle,
.head-back {
  border: none;
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  font: inherit;
  display: inline-flex;
  align-items: center;
  padding: 2px 4px;
  border-radius: 6px;
}
.head-toggle:hover,
.head-back:hover {
  color: var(--color-accent);
  background: rgba(var(--color-brand-rgb), 0.08);
}
.head-title {
  font-size: 14px;
  font-weight: 600;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.head-back {
  margin-left: auto;
  font-size: 12px;
}
/* 单栏会话头的「会话列表」是返回入口,靠左并给标题让出弹性空间 */
.chat-main-head.single-pane .head-title {
  flex: 1;
}
.head-contacts {
  margin-left: 0;
  gap: 2px;
  flex: none;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
}
/* 连接状态徽标:常在会话头最右,绿点=已连接,红点=连接中/重连 */
.conn-chip {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.conn-chip.ok .conn-dot {
  background: var(--color-green);
}
.conn-chip.bad {
  color: var(--color-danger);
}
.conn-chip.bad .conn-dot {
  background: var(--color-danger);
  animation: conn-blink 1.2s ease-in-out infinite;
}
.conn-dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}
@keyframes conn-blink {
  50% {
    opacity: 0.35;
  }
}
@media (max-width: 768px) {
  .conn-chip {
    font-size: 10px;
    gap: 4px;
  }
}
</style>
