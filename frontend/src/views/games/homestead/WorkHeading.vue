<template>
  <div class="work-intro">
    <span class="work-emblem" aria-hidden="true"><slot /></span>
    <div class="work-caption">
      <h2 :id="titleId">{{ name }}</h2>
      <p v-if="brief">{{ brief }}</p>
    </div>
    <b v-if="level" class="required-level" :class="{ 'is-short': locked }">
      {{ $t('games.homestead.workCard.level', { n: level }) }}
    </b>
  </div>
</template>

<script setup>
defineProps({ titleId: String, name: String, brief: String, level: Number, locked: Boolean })
</script>

<style scoped>
.work-intro {
  display: flex;
  gap: 12px;
  align-items: center;
  min-width: 0;
}
.work-emblem {
  --hs-material-size: 44px;
  font-size: 30px;
  display: grid;
  place-items: center;
  flex: none;
  width: 52px;
  height: 52px;
  background: var(--hs-tone);
  border-radius: 14px;
}
.work-caption {
  min-width: 0;
  flex: 1;
}
.work-caption h2 {
  margin: 0;
  font-size: 18px;
  font-weight: 720;
  line-height: 1.35;
  color: var(--color-text);
  text-wrap: balance;
  overflow-wrap: anywhere;
}
.work-caption p {
  font-size: 13px;
  font-weight: 400;
  line-height: 1.5;
  color: var(--color-text-secondary);
  margin: 3px 0 0;
  text-wrap: balance;
  overflow-wrap: anywhere;
}
.required-level {
  align-self: flex-start;
  flex-shrink: 0;
  margin-block-start: 2px;
  padding: 3px 8px;
  border-radius: 6px;
  background: var(--hs-tone);
  font-size: 12px;
  color: var(--gs-accent);
  font-weight: 650;
}
.required-level.is-short {
  color: var(--color-danger);
}
@media (max-width: 680px) {
  .work-intro {
    gap: 8px;
  }
  .work-emblem {
    --hs-material-size: 38px;
    width: 44px;
    height: 44px;
  }
  .work-caption h2 {
    font-size: 17px;
  }
  .work-caption p {
    font-size: 12px;
  }
  .work-emblem {
    font-size: 26px;
  }
}
@media (max-height: 520px) {
  .work-emblem {
    width: 40px;
    height: 40px;
    --hs-material-size: 34px;
  }
  .work-intro .work-caption p {
    margin-top: 0;
  }
}
</style>
