<template>
  <!-- 聊天对象列:本家(家庭头像入口+成员) + 亲友圈(圈内家庭→成员);点成员开私聊 -->
  <aside class="chat-rail" :class="{ narrow, fill }">
    <div v-loading="loading" class="rail-scroll">
      <button
        v-if="assistant.eligible"
        type="button"
        class="rail-item rail-room"
        :class="{ active: assistant.active }"
        :aria-label="$t('chat.assistant.title')"
        :title="$t('chat.assistant.title')"
        @click="pickContact(chatStore.openAssistant)"
      >
        <span class="rail-room-icon"
          ><el-icon :size="16"><MagicStick /></el-icon
        ></span>
        <span class="rail-name">{{ $t('chat.assistant.title') }}</span>
        <span v-if="assistant.pending" class="rail-badge" :title="$t('chat.assistant.pending')">{{ assistant.pending }}</span>
      </button>
      <!-- 本家:与圈内家庭同构(分组头 + 家庭入口 + 成员),头像用家庭封面 -->
      <div class="rail-group-label">{{ ownFamilyName }}</div>
      <button
        type="button"
        class="rail-item rail-room rail-family"
        :class="{ active: chatStore.activeKey === null }"
        @click="pickContact(chatStore.closeDm)"
      >
        <FamilyCover class="rail-avatar" :src="chatStore.ownFamily.coverImage" :alt="ownFamilyName">
          <span class="rail-room-icon"
            ><el-icon :size="16"><HomeFilled /></el-icon
          ></span>
        </FamilyCover>
        <span class="rail-name">{{ ownFamilyName }}</span>
        <span v-if="chatStore.unread" class="rail-badge">{{ chatStore.unread > 99 ? '99+' : chatStore.unread }}</span>
      </button>
      <button
        v-for="m in ownMembers"
        :key="'own' + m.id"
        type="button"
        class="rail-item"
        :class="{ active: isActivePeer(m.id) }"
        @click="openDm(m.id, memberName(m))"
      >
        <UserPresenceDot :status="statusOf(m)" :size="8">
          <img v-if="m.avatar" class="rail-avatar" :src="m.avatar" :alt="memberName(m)" />
          <span v-else class="rail-avatar rail-avatar-text">{{ memberName(m).charAt(0) }}</span>
        </UserPresenceDot>
        <span class="rail-name">{{ memberName(m) }}</span>
        <span v-if="peerUnread(m.id)" class="rail-badge">{{ peerUnread(m.id) > 99 ? '99+' : peerUnread(m.id) }}</span>
      </button>
      <div v-if="!loading && !ownMembers.length" class="rail-empty">{{ $t('chat.rail.noMembers') }}</div>

      <template v-for="c in circles" :key="c.id">
        <div class="rail-group-label">{{ c.name }}</div>
        <template v-for="f in circleFamilies(c)" :key="f.familyId">
          <!-- 亲友圈家庭聊天室入口:圈内家庭可读可发言,未读单独计数;家庭头像用家庭封面 -->
          <button
            type="button"
            class="rail-item rail-room"
            :class="{ active: isActiveRoom(f.familyId) }"
            :title="f.alias || f.familyName"
            @click="openRoom(f)"
          >
            <FamilyCover class="rail-avatar" :src="f.coverImage" :alt="f.alias || f.familyName">
              <span class="rail-room-icon"
                ><el-icon :size="16"><HomeFilled /></el-icon
              ></span>
            </FamilyCover>
            <span class="rail-name">{{ f.alias || f.familyName }}</span>
            <span v-if="roomUnread(f.familyId)" class="rail-badge">
              {{ roomUnread(f.familyId) > 99 ? '99+' : roomUnread(f.familyId) }}
            </span>
          </button>
          <button
            v-for="m in familyMembers(f.familyId)"
            :key="'c' + f.familyId + '-' + m.id"
            type="button"
            class="rail-item"
            :class="{ active: isActivePeer(m.id) }"
            :title="f.alias || f.familyName"
            @click="openDm(m.id, m.name)"
          >
            <UserPresenceDot :status="statusOf(m)" :size="8">
              <img v-if="m.avatar" class="rail-avatar" :src="m.avatar" :alt="m.name" />
              <span v-else class="rail-avatar rail-avatar-text">{{ (m.name || '?').charAt(0) }}</span>
            </UserPresenceDot>
            <span class="rail-name">{{ m.name }}</span>
            <span v-if="peerUnread(m.id)" class="rail-badge">{{ peerUnread(m.id) > 99 ? '99+' : peerUnread(m.id) }}</span>
          </button>
          <div v-if="familyLoading(f.familyId)" v-loading="true" class="rail-family-loading" />
          <div v-else-if="familyLoaded(f.familyId) && !familyMembers(f.familyId).length" class="rail-empty">
            {{ $t('chat.rail.noMembers') }}
          </div>
        </template>
      </template>
    </div>
  </aside>
</template>

<script setup>
// 联系人数据:本家成员一次拉;圈内家庭挂出后懒加载各自成员(同圈可见名单口径)。
// 未读数读 store(dmUnread),WS 实时增量已由 store 维护。
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { HomeFilled, MagicStick } from '@element-plus/icons-vue'
import { circleApi, familyApi, memberApi } from '@/api'
import { useChatStore } from '@/stores/chat'
import { useAssistantStore } from '@/stores/assistant'
import { useUserStore } from '@/stores/user'
import { resolvePresence } from '@/utils/presence'
import UserPresenceDot from '@/components/UserPresenceDot.vue'
import FamilyCover from '@/components/FamilyCover.vue'

// narrow:对象列被拖到只剩头像宽时,名字/角标收起来(未读改成头像上的小红点)
// fill:手机竖屏整页会话列表,铺满宽高并使用更大的点击行
defineProps({
  narrow: { type: Boolean, default: false },
  fill: { type: Boolean, default: false },
})
const emit = defineEmits(['select'])
function pickContact(open) {
  open()
  emit('select')
}

const chatStore = useChatStore()
const assistant = useAssistantStore()
const userStore = useUserStore()
const { t } = useI18n()

const loading = ref(false)
const ownMembers = ref([])
const circles = ref([])
const familyMembersMap = ref({})

const myId = computed(() => userStore.userInfo?.id)
const circleFamilies = (c) => (c.families || []).filter((f) => !f.self)
const memberName = (m) => m.nickname || m.username || '?'
const ownFamilyName = computed(() => chatStore.ownFamily.name || t('chat.rail.family'))
// 圈内家庭成员:列表里有自己(同圈可见名单口径),渲染时剔除
const familyMembers = (familyId) => (familyMembersMap.value[familyId] || []).filter((m) => m.id !== myId.value)
const familyLoaded = (familyId) => familyMembersMap.value[familyId] != null
const familyLoading = (familyId) => familyMembersMap.value[familyId] === 'loading'
const isActivePeer = (id) => chatStore.activePeer != null && Number(chatStore.activePeer) === Number(id)
const isActiveRoom = (id) => chatStore.activePeer == null && chatStore.activeRoomId != null && Number(chatStore.activeRoomId) === Number(id)
const peerUnread = (id) => chatStore.dmUnread[String(id)] || 0
const roomUnread = (id) => chatStore.roomUnread[String(id)] || 0
// 头像状态点:本家与圈内成员都取「列表快照 + WS 实时覆盖」
const statusOf = (m) => resolvePresence(m, chatStore.presenceMap)

const openDm = async (id, name) => {
  const picked = chatStore.openDm(id, name)
  emit('select')
  await picked
}

/** 进亲友圈家庭聊天室(读历史 + 置已读);不动当前家庭的 WS 房间绑定 */
const openRoom = async (f) => {
  const picked = chatStore.openRoom(f.familyId, f.alias || f.familyName || '')
  emit('select')
  await picked
}

// 圈内家庭成员:渲染前按需补拉(一次一个家庭,拉过就不再拉)
const ensureCircleMembers = async () => {
  for (const c of circles.value) {
    for (const f of circleFamilies(c)) {
      if (familyLoaded(f.familyId) || familyLoading(f.familyId)) continue
      familyMembersMap.value[f.familyId] = 'loading'
      try {
        familyMembersMap.value[f.familyId] = (await circleApi.familyMembers(f.familyId)) || []
      } catch {
        familyMembersMap.value[f.familyId] = []
      }
    }
  }
}

const load = async () => {
  const scope = [myId.value, userStore.userInfo?.familyId].join('/')
  loading.value = true
  try {
    const [members, circleList, family] = await Promise.allSettled([memberApi.list(), circleApi.list(), familyApi.get()])
    if (scope !== [myId.value, userStore.userInfo?.familyId].join('/')) return
    ownMembers.value = (members.status === 'fulfilled' ? members.value : []).filter((m) => m.id !== myId.value) || []
    circles.value = circleList.status === 'fulfilled' ? circleList.value || [] : []
    // 本家分组头/家庭头像与会话标题共用:名称取不到时回落 i18n 的「家庭」
    if (family.status === 'fulfilled' && family.value) {
      chatStore.ownFamily = { name: family.value.name || '', coverImage: family.value.coverImage || '' }
    }
    ensureCircleMembers()
  } finally {
    loading.value = false
  }
}

onMounted(load)
onMounted(() => assistant.refreshPending())
</script>

<style scoped>
.chat-rail {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 168px;
  flex: none;
  min-height: 0;
  border-right: 1px solid var(--color-border);
  padding-right: 8px;
  margin-right: 2px;
}
.rail-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding-bottom: 4px;
}
.rail-group-label {
  margin: 8px 2px 2px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.rail-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 6px 8px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: inherit;
  font: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition: background var(--dur-fast) var(--ease-soft);
}
.rail-item:hover {
  background: rgba(var(--color-brand-rgb), 0.08);
}
.rail-item.active {
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--color-accent);
  font-weight: 600;
}
.rail-family {
  font-weight: 600;
}
.rail-avatar {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  object-fit: cover;
  display: block;
}
/* 家庭入口没配封面时的图标兜底:占满 24px 方位,与头像同宽保证对齐 */
.rail-room-icon {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
  background: rgba(var(--color-brand-rgb), 0.12);
}
.rail-avatar-text {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-brand-text);
  background: rgba(var(--color-brand-rgb), 0.16);
}
.rail-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rail-badge {
  flex: none;
  min-width: 18px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
  color: #fff;
  background: var(--el-color-danger, #f56c6c);
}
.rail-empty {
  padding: 6px 8px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.rail-family-loading {
  height: 28px;
}
/* 整页会话列表:铺满宽高,行高与头像按触屏加大 */
.chat-rail.fill {
  width: 100%;
  min-width: 0;
  flex: 1;
  margin-right: 0;
  padding: 4px 8px 8px;
  border-right: none;
  border-radius: 0;
  background: transparent;
}
.chat-rail.fill .rail-scroll {
  gap: 2px;
  padding-bottom: 12px;
}
.chat-rail.fill .rail-group-label {
  margin: 12px 12px 4px;
  font-size: 12px;
  font-weight: 600;
}
.chat-rail.fill .rail-item {
  gap: 12px;
  padding: 10px 12px;
  border-radius: 10px;
  font-size: 14px;
}
.chat-rail.fill .rail-avatar,
.chat-rail.fill .rail-room-icon {
  width: 36px;
  height: 36px;
  font-size: 15px;
}
.chat-rail.fill .rail-empty {
  padding: 8px 12px;
}
/* 拖到只剩头像宽:收起文字与分组标题,未读缩成头像上的小红点。
   内边距补齐 1px 分隔线,让头像在整条栏位里真正居中 */
.chat-rail.narrow {
  padding-right: 1px;
  margin-right: 0;
}
.chat-rail.narrow .rail-group-label,
.chat-rail.narrow .rail-name {
  display: none;
}
.chat-rail.narrow .rail-item {
  position: relative;
  justify-content: center;
  padding: 6px 0;
}
.chat-rail.narrow .rail-badge {
  position: absolute;
  top: 3px;
  right: 3px;
  min-width: 8px;
  width: 8px;
  height: 8px;
  padding: 0;
  font-size: 0;
  line-height: 0;
}
@media (max-width: 768px) {
  .chat-rail {
    width: 132px;
  }
}
</style>
