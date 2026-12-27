<template>
  <img :src="plants[kind]" alt="" draggable="false" />
</template>
<script setup>
import berries from '@/assets/games/homestead/hands/field/berries.webp'
import flowers from '@/assets/games/homestead/hands/field/flowers.webp'
import blue from '@/assets/games/homestead/hands/field/blue.webp'
import web from '@/assets/games/homestead/hands/field/web.webp'
import silk from '@/assets/games/homestead/hands/field/silk.webp'
import wisteria from '@/assets/games/homestead/hands/field/wisteria.webp'

defineProps({ kind: { type: Number, required: true } })
const plants = [berries, flowers, blue, web, silk, wisteria]
</script>
