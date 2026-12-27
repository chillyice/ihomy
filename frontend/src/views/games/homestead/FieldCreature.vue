<template>
  <img :src="creatures[tier - 1]" :class="{ left: !right }" alt="" draggable="false" />
</template>
<script setup>
import donkey from '@/assets/games/homestead/hands/field/donkey.webp'
import sheep from '@/assets/games/homestead/hands/field/sheep.webp'
import roe from '@/assets/games/homestead/hands/field/roe.webp'
import reindeer from '@/assets/games/homestead/hands/field/reindeer.webp'
import alpaca from '@/assets/games/homestead/hands/field/alpaca.webp'
import camel from '@/assets/games/homestead/hands/field/camel.webp'
import deer from '@/assets/games/homestead/hands/field/deer.webp'
import sable from '@/assets/games/homestead/hands/field/sable.webp'
import phoenix from '@/assets/games/homestead/hands/field/phoenix.webp'

defineProps({ tier: Number, right: Boolean })
const creatures = [donkey, sheep, roe, reindeer, alpaca, camel, deer, sable, phoenix]
</script>
<style scoped>
.left {
  scale: -1 1;
}
</style>
