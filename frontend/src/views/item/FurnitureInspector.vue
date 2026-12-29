<template>
  <PlanInspector
    :name="draft?.name || furn?.name || $t('windowTools.furnCustom')"
    :title="$t(draft ? 'windowTools.furnPlace' : 'windowTools.inspectFurn')"
    @close="$emit('close')"
  >
    <div v-if="draft" class="prop-group">
      <div class="prop-summary" aria-live="polite">
        <strong v-if="!draft.width || !draft.depth">{{ $t('windowTools.furnConfirmSize') }}</strong>
        <strong v-else-if="!draft.center">{{ $t('windowTools.furnFit') }}</strong>
        <template v-else>
          <label v-if="placement?.options.length > 1">
            {{ $t('windowTools.furnRoom') }}
            <el-select v-model="draft.roomId" :placeholder="$t('windowTools.furnWhere')">
              <el-option v-for="r in placement.options" :key="r.id" :value="r.id" :label="r.name" />
            </el-select>
          </label>
          <strong v-else-if="placement?.room">{{ placement.room.name }}</strong>
          <span v-if="!placement?.valid" class="prop-alert">{{
            $t(placement?.options.length > 1 && !placement.room ? 'windowTools.furnWhere' : 'windowTools.furnOut')
          }}</span>
          <span v-if="placement?.overlaps.length" class="prop-alert">{{
            $t('planStudio.overlap', { names: placement.overlaps.slice(0, 3).join($t('windowTools.nameSeparator')) })
          }}</span>
          <span v-if="placement?.walls.length === 2 && placement.valid" class="prop-note">{{
            $t('planStudio.fromWalls', { a: fmtM(placement.walls[0].distance, scale), b: fmtM(placement.walls[1].distance, scale) })
          }}</span>
          <span v-else-if="placement?.wall && placement.valid" class="prop-note">{{
            $t('windowTools.furnDist', { m: fmtM(placement.wall.distance, scale) })
          }}</span>
        </template>
        <div class="prop-buttons">
          <el-button @click="$emit('close')">{{ $t('common.cancel') }}</el-button>
          <el-button type="primary" :disabled="!placement?.valid || !draft.name.trim()" @click="$emit('confirm')">{{
            $t('windowTools.furnDone')
          }}</el-button>
        </div>
      </div>
      <div v-if="!draft.id" class="fields">
        <label>{{ $t('windowTools.furnName') }}<el-input v-model="draft.name" maxlength="50" @keydown.enter.prevent /></label>
        <label
          >{{ $t('windowTools.furnType')
          }}<el-select v-model="draft.type"
            ><el-option v-for="type in types" :key="type" :label="presetName(type)" :value="type" /></el-select
        ></label>
      </div>
      <div class="fields">
        <label v-for="key in ['width', 'depth']" :key="key"
          >{{ $t(key === 'width' ? 'windowTools.furnWidth' : 'windowTools.furnDepth') }}
          <el-input-number
            v-model="draft[key]"
            :aria-label="$t(key === 'width' ? 'windowTools.furnWidth' : 'windowTools.furnDepth')"
            :precision="3"
            :controls="false"
            :min="0.001"
            :max="100"
            :step="0.01"
            inputmode="decimal"
          />
        </label>
      </div>
      <div class="prop-buttons">
        <el-button @click="swap"
          >{{ $t('windowTools.furnTurn') }}<span v-if="facing"> · {{ draft.rotation }}°</span></el-button
        >
        <el-button :disabled="!placement?.wall" @click="draft.center = centerOf(placement.wall.target)">{{
          $t('windowTools.furnWall')
        }}</el-button>
      </div>
      <NudgePad :disabled="!draft.center" @move="(x, y) => $emit('nudge', x, y)" />
      <label v-if="floors.length > 1"
        >{{ $t('windowTools.furnLayer') }}
        <el-select :model-value="floor" @change="$emit('level', $event)"
          ><el-option v-for="f in floors" :key="f" :label="f + 'F'" :value="f"
        /></el-select>
      </label>
    </div>
    <div v-else-if="furn" class="prop-group">
      <div class="prop-summary">
        <div class="prop-row">
          <span>{{ room?.name }}</span
          ><b>{{ fmtM(furn.w, scale) }} × {{ fmtM(furn.h, scale) }} m</b>
        </div>
        <span v-if="facing">{{ $t('planStudio.facing', { n: furn.rotation ?? 0 }) }}</span>
        <span v-if="!room || !fitsRoom(furn, outlineOf(room))" class="prop-alert">{{ $t('windowTools.furnOut') }}</span>
        <span v-if="locked" class="prop-note">{{ $t('windowTools.furnLocked') }}</span>
        <div class="prop-buttons">
          <el-button type="primary" :disabled="locked" @click="$emit('adjust')">{{ $t('windowTools.furnAdjust') }}</el-button>
          <el-button :aria-pressed="locked" @click="$emit('lock')">{{
            $t(locked ? 'windowTools.furnUnlock' : 'windowTools.furnLock')
          }}</el-button>
        </div>
      </div>
      <div class="prop-buttons">
        <el-button @click="$emit('contents')">{{ $t('windowTools.furnItems') }} · {{ count }}</el-button>
        <el-button @click="$emit('record')">{{ $t('windowTools.furnAdd') }}</el-button>
      </div>
      <NudgePad :disabled="locked" @move="(x, y) => $emit('nudge', x, y)" />
      <label v-if="floors.length > 1"
        >{{ $t('windowTools.furnMove') }}
        <el-select :disabled="locked" :model-value="floor" @change="$emit('level', $event)"
          ><el-option v-for="f in floors" :key="f" :label="f + 'F'" :value="f"
        /></el-select>
      </label>
      <hr class="prop-divider" />
      <div class="prop-buttons">
        <el-button @click="$emit('edit')">{{ $t('common.edit') }}</el-button>
        <el-button :disabled="locked" @click="$emit('unplace')">{{ $t('windowTools.furnLibrary') }}</el-button>
      </div>
      <details>
        <summary>{{ $t('windowTools.furnMore') }}</summary>
        <el-button :disabled="locked" text type="danger" @click="$emit('remove')">{{ $t('windowTools.furnDelete') }}</el-button>
      </details>
    </div>
  </PlanInspector>
</template>

<script setup>
import PlanInspector from './PlanInspector.vue'
import NudgePad from './NudgePad.vue'
import { centerOf, outlineOf, fitsRoom, rotatePlacement } from './planEdit'
import { fmtM } from './floorPlanCanvasUtil'
defineProps({
  facing: Boolean,
  furn: Object,
  room: Object,
  scale: Number,
  placement: Object,
  locked: Boolean,
  floors: Array,
  floor: Number,
  count: Number,
  types: Array,
  presetName: Function,
})
const draft = defineModel('draft', { default: null })
defineEmits(['close', 'confirm', 'nudge', 'level', 'adjust', 'lock', 'contents', 'record', 'edit', 'unplace', 'remove'])
function swap() {
  draft.value = rotatePlacement(draft.value)
}
</script>
<style scoped>
.fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
label {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
summary {
  cursor: pointer;
  color: var(--color-text-secondary);
  padding-block: 6px;
}
</style>
