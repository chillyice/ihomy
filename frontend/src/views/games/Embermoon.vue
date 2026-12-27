<template>
  <GameShell :title="$t('games.embermoon.title')" body-align="stretch" sound default-wide>
    <template #rules>
      <p>{{ t('quest') }}</p>
      <p>{{ t('controls') }}</p>
      <p>{{ t('tips') }}</p>
      <p>{{ t('auto') }}</p>
    </template>
    <template #default="{ rulesOpen }">
      <Stage v-if="member != null" :key="member" :suspended="rulesOpen" :storage-key="memberSavePrefix(member) + 'embermoon:v1'" />
    </template>
  </GameShell>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import GameShell from '@/components/games/GameShell.vue'
import { useUserStore } from '@/stores/user'
import { memberSavePrefix } from '@/utils/games/saveFile'
import Stage from './embermoon/Stage.vue'
import { messages } from './embermoon/text.js'

const { t } = useI18n({ useScope: 'local', messages })
const user = useUserStore()
const member = computed(() => user.userInfo?.id)
</script>
