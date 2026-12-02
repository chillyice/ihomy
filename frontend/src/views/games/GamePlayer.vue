<template>
  <EmulatorPlayer
    v-if="game && isEmulatorType(game.type)"
    :src="game.fileUrl"
    :title="game.name"
    :game-id="game.id"
    :system="game.type"
    show-back
  />
  <DesktopGame v-else-if="game && isDesktopType(game.type)" :game="game" />
  <FlashPlayer v-else-if="game && game.type !== 'LINK'" :src="game.fileUrl" :title="game.name" show-back />
</template>

<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import FlashPlayer from '@/views/tools/FlashPlayer.vue'
import EmulatorPlayer from '@/views/games/EmulatorPlayer.vue'
import DesktopGame from '@/views/games/DesktopGame.vue'
import { isEmulatorType } from '@/utils/games/emulatorSystems'
import { isDesktopType } from '@/utils/games/desktopGames'
import { importedGameLocation } from '@/utils/games/gameCategory'
import { gameApi } from '@/api'
import { recordDoing } from '@/utils/lastDoing'

const route = useRoute()
const router = useRouter()
const game = ref(null)

watch(
  () => route.name === 'GamePlayer' && route.params.id,
  async (id, _, onCleanup) => {
    game.value = null
    if (!id) return
    let active = true
    onCleanup(() => {
      active = false
    })
    const data = await gameApi.get(id)
    if (!active || !data) return
    const target = router.resolve(importedGameLocation(data, route))
    if (route.fullPath !== target.fullPath) router.replace(target.fullPath)
    if (data.type === 'LINK') return
    game.value = data
    recordDoing({ kind: 'GAME', id: target.path, title: data.name })
  },
  { immediate: true },
)
</script>
