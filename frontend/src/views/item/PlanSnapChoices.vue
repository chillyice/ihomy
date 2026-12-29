<template>
  <section
    role="dialog"
    :aria-label="heading"
    class="snap-choices"
    :class="{ bottom: choice.bottom }"
    @keydown.esc.prevent.stop="$emit('cancel')"
  >
    <header>
      <strong>{{ heading }}</strong
      ><button type="button" :aria-label="$t('common.close')" @click="$emit('cancel')">×</button>
    </header>
    <div class="detail">
      <svg viewBox="0 0 120 120" aria-hidden="true">
        <path d="M60 0v120M0 60h120" class="cross" />
        <polygon
          v-for="room in candidates"
          :key="room.id"
          :class="{ chosen: room.id === active.id }"
          :points="room.poly.map((p) => project(p).join(',')).join(' ')"
        />
        <circle
          v-for="(opt, i) in choice.objects ? [] : choice.options"
          :key="i"
          :cx="project(opt.point)[0]"
          :cy="project(opt.point)[1]"
          r="4"
        />
        <g :transform="'translate(' + project(active.point).join(',') + ')'">
          <circle r="10" class="selected" />
          <text y="4">{{ index + 1 }}</text>
        </g>
      </svg>
      <div class="targets">
        <button
          v-for="(opt, i) in choice.options"
          :key="i"
          type="button"
          @pointerenter="index = i"
          @focus="index = i"
          :class="{ active: index === i }"
          @click="$emit('choose', opt)"
        >
          <span>{{ i + 1 }}</span>
          <div>
            {{ opt.name }}<small v-if="choice.objects">{{ opt.hint }}</small
            ><small v-else>{{
              $t(opt.kind === 'edge' ? 'windowTools.edgeNumber' : 'windowTools.pointNumber', { n: opt.index + 1 })
            }}</small>
          </div>
        </button>
        <button v-if="!choice.selecting" type="button" @click="$emit('choose', null)">{{ $t('windowTools.rawPoint') }}</button>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
const { t } = useI18n()
const props = defineProps({ choice: { type: Object, required: true }, rooms: { type: Array, required: true } })
defineEmits(['choose', 'cancel'])
const heading = computed(() =>
  t(props.choice.objects ? 'planStudio.pickOverlap' : props.choice.selecting ? 'windowTools.pickFeature' : 'windowTools.snapChoice'),
)
const index = ref(0)
const active = computed(() => props.choice.options[index.value] || props.choice.options[0])
const candidates = computed(() =>
  props.choice.objects
    ? [...props.choice.options.filter((o) => o !== active.value), active.value]
    : props.rooms.filter((r) => props.choice.options.some((o) => o.id === r.id)),
)
const project = (p) => [60 + (p.x - props.choice.origin.x) * props.choice.k, 60 + (p.y - props.choice.origin.y) * props.choice.k]
</script>
<style scoped>
.snap-choices {
  z-index: var(--z-content);
  position: absolute;
  inset: 8px 8px auto auto;
  max-height: calc(100% - 16px);
  width: min(302px, calc(100% - 16px));
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 14px;
  box-shadow: 0 6px 24px #241b1538;
  color: var(--color-text);
  font-size: 13px;
  overflow: auto;
  overscroll-behavior: contain;
}
.snap-choices.bottom {
  inset: auto 8px 8px auto;
}
header,
button,
.detail {
  display: flex;
  align-items: center;
  gap: 8px;
}
header {
  padding-inline: 13px 4px;
  justify-content: space-between;
}
button {
  color: inherit;
  font: inherit;
  line-height: 1.35;
  min-height: 44px;
  background: transparent;
  border: 0;
  border-radius: 8px;
  cursor: pointer;
  text-align: left;
}
button:focus-visible {
  outline: 2px solid currentColor;
  outline-offset: -2px;
}
header button {
  width: 44px;
  justify-content: center;
  font-size: 19px;
}
.detail {
  padding: 0 10px 10px;
  align-items: flex-start;
}
svg {
  width: 40%;
  flex: none;
  position: sticky;
  top: 8px;
  border-radius: 11px;
  background: #fbf4e9;
  border: 1px solid #d5c6b5;
}
.cross {
  stroke: #c6ab86;
  stroke-dasharray: 3 3;
}
polygon {
  fill: #674f3220;
  stroke: #846848;
  stroke-width: 1.2;
}
polygon.chosen {
  fill: #43806a27;
  stroke: #25604c;
  stroke-width: 2;
}
circle {
  fill: #876343;
  stroke: white;
  stroke-width: 1.5;
}
.selected {
  fill: #22624d;
}
text {
  fill: white;
  text-anchor: middle;
  font-weight: 650;
  font-size: 11px;
}
.targets {
  flex: 1;
  min-width: 0;
}
.targets button {
  width: 100%;
  padding: 5px 8px;
  overflow-wrap: anywhere;
}
.targets span,
.targets small {
  font-size: 12px;
  color: var(--color-text-secondary);
  display: block;
}
.targets span {
  font-variant-numeric: tabular-nums;
}
.targets .active {
  box-shadow: inset 0 0 0 1px var(--color-brand);
  background: var(--color-card-2);
}
</style>
