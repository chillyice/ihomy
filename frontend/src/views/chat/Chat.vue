<!-- 聊天室页(V3.3→V11.55):家庭房间实时聊天。WS 连接由 stores/chat.js 全局单例持有,
     消息区/输入区组装在 ChatPanel(与全局浮窗共用) -->
<template>
  <div class="page chat-page">
    <Breadcrumb v-if="theme.theme !== 'window'" :items="[{ label: $t('chat.title') }]" />
    <div
      ref="chatBox"
      class="chat-box card"
      :class="{ 'keyboard-open': !!keyboardFrame, 'has-chat-float': chatFloatOn }"
      :style="keyboardFrame"
    >
      <header v-if="!mobileShell && theme.theme === 'window'" class="room-heading">
        <div>
          <small>{{ user.userInfo?.nickname }}</small>
          <h2>{{ $t(route.query.target === 'assistant' ? 'chat.assistant.title' : 'chat.title') }}</h2>
        </div>
        <label class="float-toggle">{{ $t('chat.floatToggle') }} <el-switch v-model="chatFloatOn" /></label>
      </header>
      <div v-else-if="!mobileShell" class="chat-title">
        <span class="chat-title-text"
          >{{ $t('chat.title') }} <span class="online-hint">{{ $t('chat.onlineHint') }}</span></span
        >
        <!-- 浮窗开关:关掉后全局聊天浮窗不再显示;拖到底部删除条关的也是它 -->
        <label class="float-toggle">
          <span class="float-toggle-label">{{ $t('chat.floatToggle') }}</span>
          <el-switch v-model="chatFloatOn" size="small" />
        </label>
      </div>
      <!-- 手机版:聊天室标题与顶栏合并,浮窗开关挪到顶栏右侧 -->
      <Teleport v-if="mobileShell" to="#mobile-header-actions" defer>
        <label class="float-toggle header-float-toggle" :title="$t('chat.floatToggle')">
          <span class="float-toggle-label">{{ $t('chat.floatToggle') }}</span>
          <el-switch v-model="chatFloatOn" size="small" :aria-label="$t('chat.floatToggle')" />
        </label>
      </Teleport>

      <div v-if="theme.theme === 'window' && route.query.target === 'assistant' && chatStore.activeKey === 'ai'" class="assistant-desk">
        <aside>
          <router-link to="/chat">{{ $t('windowTools.contacts') }}</router-link
          ><strong>{{ $t('windowTools.privateChat') }}</strong> <router-link to="/plan">{{ $t('windowTools.scheduleLink') }}</router-link
          ><router-link to="/item?focus=search">{{ $t('windowTools.find') }}</router-link>
        </aside>
        <section><AssistantConversation /></section>
      </div>
      <ChatContactRail v-else-if="showContacts" :key="familyScope" class="window-contacts" :fill="portraitPane" @select="selected" />
      <div v-else-if="theme.theme === 'window' && !singlePane" class="family-inbox">
        <aside>
          <h3>{{ $t('windowTools.contacts') }}</h3>
          <ChatContactRail :key="familyScope" @select="selected" />
        </aside>
        <ChatPanel single-pane @contacts="focusContacts" @select="selected" />
      </div>
      <ChatPanel v-else :single-pane="singlePane" @contacts="backToContacts" @select="selected" />
    </div>
  </div>
</template>

<script setup>
// 页面壳:声明在看状态、拉历史、补建连接;离开不断开(全局连接,浮窗/未读继续收)
import { computed, ref, onBeforeUnmount, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useChatStore } from '@/stores/chat'
import { useCallStore } from '@/stores/call'
import { isHostedPage } from '@/native/hostSession'
import { useThemeStore } from '@/stores/theme'
import { useUserStore } from '@/stores/user'
import { useDevice } from '@/composables/useDevice'
import { useLayoutState } from '@/composables/useLayoutState'
import { chatKeyboardFrame } from '@/utils/adaptiveLayout'
import { useFloatsStore } from '@/stores/floats'
import Breadcrumb from '@/components/Breadcrumb.vue'
import ChatPanel from '@/components/chat/ChatPanel.vue'
import AssistantConversation from '@/components/chat/AssistantConversation.vue'
import ChatContactRail from '@/components/chat/ChatContactRail.vue'

const chatStore = useChatStore()
const floatsStore = useFloatsStore()
const route = useRoute()
const router = useRouter()
const user = useUserStore()
const theme = useThemeStore()
const { isWide, isMobile, isLandscape, isPhone, isTablet } = useDevice()
// 手机壳(纯 OPS 走旧控制台,没有手机页头)才把标题并进顶栏、挂浮窗开关
const mobileShell = computed(() => isMobile.value && !user.isPureOps)
const windowSinglePane = computed(() => theme.theme === 'window' && !isWide.value)
// 手机竖屏先展示整页会话列表,点选对象后再进入单个会话;横屏仍保留对象列并排
const portraitPane = computed(() => isMobile.value && !isLandscape.value)
const singlePane = computed(() => windowSinglePane.value || portraitPane.value)
const familyScope = computed(() => [user.userInfo?.id, user.userInfo?.familyId].join('/'))
// 首次进竖屏仍展示联系人。双栏收窄时保留眼前的对话，草稿继续由聊天 store 按会话管理。
const fromWide = ref(false)
useLayoutState({ fromWide })
watch(
  singlePane,
  (single) => {
    if (!single) fromWide.value = true
  },
  { immediate: true },
)
watch([familyScope, () => route.query.target], () => {
  fromWide.value = !singlePane.value
})
const continuedChat = computed(() => singlePane.value && fromWide.value && !route.query.target)
const showContacts = computed(() => singlePane.value && !continuedChat.value && !['assistant', 'conversation'].includes(route.query.target))
const chatBox = ref(null)
const keyboardFrame = ref(null)
let restingHeight = 0
let restingWidth = 0
function fitKeyboard() {
  const width = window.innerWidth
  const editing =
    chatBox.value?.contains(document.activeElement) &&
    document.activeElement.matches('textarea,input:not([type="checkbox"]):not([type="range"])')
  if (width !== restingWidth || (!editing && !keyboardFrame.value)) {
    restingWidth = width
    restingHeight = window.innerHeight
  }
  keyboardFrame.value = chatKeyboardFrame({
    active: !showContacts.value && (editing || !!keyboardFrame.value),
    touch: isPhone.value || isTablet.value,
    restingHeight,
    layoutHeight: window.innerHeight,
    viewport: window.visualViewport,
  })
  document.documentElement.classList.toggle('window-chat-keyboard', !!keyboardFrame.value)
}
function selected() {
  // 桌面暖居是并排双栏,选对象不切路由;窗边主题与竖屏单栏才走 target 切换
  if (theme.theme !== 'window' && !singlePane.value && !route.query.target) return
  const target = chatStore.activeKey === 'ai' ? 'assistant' : 'conversation'
  if (showContacts.value) chatStore.chatPageActive = true
  if (chatStore.activeKey == null && chatStore.unread) chatStore.loadHistory({ force: true, markRead: true })
  if (route.query.target === target) return
  router[showContacts.value ? 'push' : 'replace']({ path: '/chat', query: { target } })
}
function backToContacts() {
  if (continuedChat.value) {
    fromWide.value = false
    if (chatStore.activeKey === 'ai') chatStore.closeDm()
    return
  }
  // 竖屏会话是从会话列表 push 进来的:能回退就回退,深链直达时替换成列表
  if (portraitPane.value) {
    if (window.history.state?.back === '/chat') router.back()
    else router.replace({ path: '/chat' })
    return
  }
  navigateBack(router)
}
function focusContacts() {
  chatBox.value?.querySelector('.family-inbox aside button')?.focus()
}
watch(
  () => [route.query.target, familyScope.value],
  ([target]) => {
    if (target === 'assistant' && chatStore.activeKey !== 'ai') chatStore.openAssistant()
    else if (
      target !== 'assistant' &&
      !continuedChat.value &&
      chatStore.activeKey === 'ai' &&
      (theme.theme === 'window' || singlePane.value)
    )
      chatStore.closeDm()
  },
  { immediate: true },
)
watch(showContacts, (show) => {
  if (show) fitKeyboard()
  chatStore.chatPageActive = !show
})

/** 聊天浮窗显隐(本机偏好):与浮窗拖到底部删除条共用同一个键 */
const chatFloatOn = computed({
  get: () => floatsStore.chat,
  set: (v) => floatsStore.setChat(v),
})

function closeHostedCall() {
  const calls = useCallStore()
  if (calls.inCall) calls.hangup()
}

onMounted(() => {
  if (isHostedPage) window.addEventListener('ihomy-close-call', closeHostedCall)
  fitKeyboard()
  window.addEventListener('resize', fitKeyboard)
  window.visualViewport?.addEventListener('resize', fitKeyboard)
  window.visualViewport?.addEventListener('scroll', fitKeyboard)
  document.addEventListener('focusin', fitKeyboard)
  chatStore.chatPageActive = !showContacts.value
  // 建连与拉历史互不依赖:先建连,别让历史请求(含续期)拖住 WS;
  // loadHistory 内部吞掉单路失败且会置 hydrated,失败也不会让消息区永久转圈
  chatStore.ensureConnected()
  chatStore.loadHistory({ force: true, markRead: chatStore.viewing && chatStore.activeKey == null })
})
onBeforeUnmount(() => {
  if (isHostedPage) {
    closeHostedCall()
    window.removeEventListener('ihomy-close-call', closeHostedCall)
  }
  window.removeEventListener('resize', fitKeyboard)
  window.visualViewport?.removeEventListener('resize', fitKeyboard)
  window.visualViewport?.removeEventListener('scroll', fitKeyboard)
  document.removeEventListener('focusin', fitKeyboard)
  document.documentElement.classList.remove('window-chat-keyboard')
  chatStore.chatPageActive = false
})
</script>

<style scoped>
:global(html.window-chat-keyboard .mobile-tabbar),
:global(html.window-chat-keyboard .window-player),
:global(html.window-chat-keyboard .chat-float-ball) {
  visibility: hidden;
}
/* 输入区固定到可见视口。平板侧栏与桌沿在外层，聚焦时让键盘上方的会话完整显示。 */
:global(html.window-chat-keyboard :is(.gc-wrap, .app-main)) {
  z-index: var(--z-immersive);
}
html.window-chat-keyboard .chat-page .chat-box.keyboard-open {
  transform: none;
  --keyboard-top: 0px;
  --keyboard-height: 100dvh;
  position: fixed;
  inset: var(--keyboard-top) 0 auto;
  box-sizing: border-box;
  height: var(--keyboard-height);
  min-height: 0;
  border-radius: 0;
  padding: 6px max(10px, env(safe-area-inset-right)) 6px max(10px, env(safe-area-inset-left));
  padding-top: max(6px, calc(var(--safe-area-inset-top, env(safe-area-inset-top, 0px)) - var(--keyboard-top)));
  z-index: var(--z-overlay);
}
.keyboard-open .chat-title {
  display: none;
}
@media (orientation: landscape) and (max-height: 500px) {
  .keyboard-open :deep(.composer-toolbar) {
    display: none;
  }
}
.window-contacts {
  width: 100%;
  min-height: 0;
  flex: 1;
}
:global(html.theme-window .chat-box) {
  min-height: min(320px, 50dvh);
  height: min(740px, calc(100dvh - 180px));
}
.chat-box {
  position: relative;
  display: flex;
  flex-direction: column;
  height: calc(100vh - 220px);
  min-height: 420px;
  padding: 16px 18px;
}
.chat-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 12px;
}
.float-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  font-weight: 400;
  color: var(--color-text-secondary);
  cursor: pointer;
  flex-shrink: 0;
}
.header-float-toggle {
  gap: 6px;
  white-space: nowrap;
}
.online-hint {
  font-size: 12px;
  color: var(--color-text-secondary);
  font-weight: 400;
  margin-left: 8px;
}

@media (max-width: 768px) {
  .chat-box {
    height: calc(100vh - 120px);
    min-height: 300px;
    padding: 12px;
  }
  .chat-title {
    font-size: 14px;
    margin-bottom: 8px;
  }
  .online-hint {
    display: none;
  }
}

/* 通信簿的布封、索引签和信纸只属于整页聊天室；浮窗也会复用里面的组件。 */
html.theme-warm .chat-box {
  --chat-inset: clamp(8px, 1.4vw, 18px);
  padding: 0;
  background-color: var(--color-card);
  background-image: var(--caption-paper);
  background-size: auto, var(--home-grain-size);
  border-color: var(--mat-edge);
  border-radius: 12px;
}
html.theme-warm .chat-box:hover {
  transform: none;
  box-shadow: var(--shadow);
}
html.theme-warm .chat-title {
  margin: 0;
  padding: 8px var(--chat-inset);
  min-height: 48px;
  flex: none;
  border-radius: 11px 11px 0 0;
  background: var(--album-cloth-cover);
  background-blend-mode: soft-light;
  color: var(--album-cloth-ink);
  box-shadow: inset 0 -3px rgb(34 38 26 / 24%);
}
html.theme-warm .chat-title-text {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 700;
}
html.theme-warm .chat-title-text::before {
  content: '';
  width: 52px;
  height: 36px;
  flex: none;
  background: url('@/assets/windowdesk/envelope.webp') center / contain no-repeat;
}
html.theme-warm .chat-title :is(.online-hint, .float-toggle) {
  color: inherit;
}
html.theme-warm .chat-page :deep(.chat-rail) {
  padding-top: 8px;
  background-color: var(--color-card-2);
  border-radius: 0 0 0 11px;
}
html.theme-warm .chat-page :deep(.rail-item.active) {
  color: var(--color-text);
  background-color: var(--color-card);
  background-image: var(--caption-paper);
  box-shadow: inset 3px 0 var(--color-accent);
  border-radius: 0 8px 8px 0;
}
html.theme-warm .chat-page :deep(.chat-main-head),
html.theme-warm .chat-page :deep(.chat-composer),
html.theme-warm .chat-page :deep(.assistant-compose) {
  padding: 8px var(--chat-inset);
}
html.theme-warm .chat-page :deep(.chat-composer) {
  border-top: 1px solid var(--mat-edge);
}
html.theme-warm .chat-page :deep(.msg-list),
html.theme-warm .chat-page :deep(.assistant-stream) {
  padding: 12px var(--chat-inset);
  background: repeating-linear-gradient(transparent 0 27px, var(--color-line) 27px 28px);
}
html.theme-warm .chat-page :deep(.msg-bubble:not(.is-card)),
html.theme-warm .chat-page :deep(.assistant-bubble) {
  border: 1px solid var(--mat-edge);
  border-radius: 2px 12px 12px;
  background: var(--color-card);
}
html.theme-warm .chat-page :deep(.mine .msg-bubble:not(.is-card)),
html.theme-warm .chat-page :deep(.assistant-bubble.mine) {
  border-radius: 12px 2px 12px 12px;
  background: var(--color-card-2);
}
@media (max-width: 768px) {
  /* 暖居窄屏横放(仍有对象列并排)时,在会话和联系人下方留一整行写信,展开或拖宽联系人时也能点到每个工具;
     竖屏单栏时没有 rail-slot,消息区与输入区都铺满整行。 */
  html.theme-warm .chat-page :deep(.chat-panel-body:has(.rail-slot):has(.chat-composer)) {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    grid-template-rows: auto minmax(0, 1fr) auto;
  }
  html.theme-warm .chat-page :deep(.chat-panel-body:has(.rail-slot):has(.chat-composer) .chat-main:has(.chat-composer)) {
    display: contents;
  }
  html.theme-warm .chat-page :deep(.chat-panel-body:has(.rail-slot):has(.chat-composer) .rail-slot) {
    grid-row: 1 / 3;
  }
  html.theme-warm .chat-page :deep(.chat-panel-body:has(.rail-slot):has(.chat-composer) .chat-composer) {
    grid-column: 1 / -1;
  }
  html.theme-warm .chat-page :deep(.composer-toolbar) {
    flex-wrap: wrap;
  }
  /* 竖屏整页会话列表:铺满宽高,去掉对象列的侧栏底色与右边框 */
  html.theme-warm .chat-page :deep(.chat-rail.fill) {
    padding: 4px 8px 8px;
    background-color: transparent;
    border-radius: 0;
  }
}
@media (any-pointer: coarse), (max-width: 768px) {
  .header-float-toggle {
    min-height: 44px;
    min-width: 44px;
    justify-content: center;
  }
  html .chat-page :deep(.chat-main-head),
  html.theme-warm .chat-page :deep(.chat-main-head) {
    padding-block: 2px;
  }
  .chat-page :deep(.assistant-compose textarea) {
    font-size: max(1rem, 16px);
  }
}
</style>
