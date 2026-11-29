<template>
  <aside class="hs-rail">
    <button
      v-for="skill in skillRows"
      :key="skill.code"
      type="button"
      class="hs-skill"
      :class="{ 'is-on': skill.code === activeSkill, 'is-working': skill.code === workingSkill }"
      @click="$emit('select', skill.code)"
    >
      <span class="hs-skill-icon" aria-hidden="true">{{ skill.icon }}</span>
      <span class="hs-skill-body">
        <span class="hs-skill-name">{{ skill.name }}</span>
        <i class="hs-skill-bar"><b :style="{ width: skill.percent + '%' }"></b></i>
      </span>
      <b class="hs-skill-lv">{{ skill.maxed ? $t('games.homestead.maxedLevel') : $t('games.homestead.level', { n: skill.level }) }}</b>
    </button>
  </aside>
</template>

<script setup>
// 左栏技能门类:显示等级与进度,点击选中(选中态由页面持有)。
defineProps({
  activeSkill: null,
  selectedSkill: null,
  skillRows: null,
  workingSkill: null,
})
defineEmits(['select'])
</script>
