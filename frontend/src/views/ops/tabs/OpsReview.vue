<script setup>
import Review from '../../../../store/Review.vue'
import { useUserStore } from '@/stores/user'
import { usePrivacyMessages } from '../../usePrivacyMessages'
const user = useUserStore()
usePrivacyMessages()
</script>
<template>
  <Review v-if="user.isOps" :key="user.userInfo.id" :user="user.userInfo" embedded />
</template>
