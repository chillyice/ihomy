<template>
  <!-- 调试面板:只在测试环境(app.dev-tools-enabled=true)出现,直接改存档,不走正常产出链 -->
  <el-dialog
    :model-value="modelValue"
    class="dialog-md hs-dialog"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.dev.title')"
    :lock-scroll="false"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <p class="hs-dev-note">{{ $t('games.homestead.dev.note') }}</p>

    <!-- 物品数量 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.itemTitle') }}</h4>
      <div class="hs-dev-row">
        <el-select
          v-model="form.itemCode"
          class="hs-dev-select"
          filterable
          :teleported="!isFullscreen"
          :placeholder="$t('games.homestead.dev.itemLabel')"
          @change="onItemPick"
        >
          <el-option v-for="row in items" :key="row.code" :value="row.code" :label="row.name">
            <span>{{ row.name }}</span>
            <em class="hs-dev-option-extra">×{{ compact(row.qty) }}</em>
          </el-option>
        </el-select>
        <el-input-number v-model="form.qty" :min="0" :max="1000000000" :step="10" controls-position="right" />
        <el-button type="primary" size="small" plain :disabled="busy || !form.itemCode" @click="saveItem">
          {{ $t('games.homestead.dev.itemSave') }}
        </el-button>
      </div>
    </section>

    <!-- 铜板 / 探险点 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.walletTitle') }}</h4>
      <div class="hs-dev-row">
        <label class="hs-dev-label">{{ $t('games.homestead.dev.coinsLabel') }}</label>
        <el-input-number v-model="form.coins" :min="0" :step="100" controls-position="right" />
        <label class="hs-dev-label">{{ $t('games.homestead.dev.pointsLabel') }}</label>
        <el-input-number v-model="form.points" :min="0" :max="100000000" :step="100" controls-position="right" />
        <el-button type="primary" size="small" plain :disabled="busy" @click="saveWallet">
          {{ $t('games.homestead.dev.walletSave') }}
        </el-button>
      </div>
    </section>

    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.tabRiver') }}</h4>
      <div class="hs-dev-row">
        <el-button type="primary" size="small" plain :disabled="busy" @click="changeVoyage(true)">{{ tr('reset') }}</el-button>
        <el-input-number
          v-model="shells"
          :aria-label="tr('add')"
          :min="1"
          :max="100000"
          :precision="0"
          :step="100"
          controls-position="right"
        />
        <el-button type="primary" size="small" plain :disabled="busy || !shells" @click="changeVoyage(false)">{{ tr('add') }}</el-button>
      </div>
    </section>

    <!-- 技能等级与经验 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.skillTitle') }}</h4>
      <div class="hs-dev-row">
        <el-select
          v-model="form.skillCode"
          class="hs-dev-select"
          filterable
          :teleported="!isFullscreen"
          :placeholder="$t('games.homestead.dev.skillLabel')"
          @change="onSkillPick"
        >
          <el-option v-for="row in skills" :key="row.code" :value="row.code" :label="row.name" />
        </el-select>
        <label class="hs-dev-label">{{ $t('games.homestead.dev.levelLabel', { max: maxLevel }) }}</label>
        <el-input-number v-model="form.level" :min="1" :max="maxLevel" controls-position="right" />
        <label class="hs-dev-label">{{ $t('games.homestead.dev.xpLabel') }}</label>
        <el-input-number v-model="form.xp" :min="0" :step="100" controls-position="right" />
      </div>
      <div class="hs-dev-row">
        <el-button type="primary" size="small" plain :disabled="busy || !form.skillCode" @click="saveSkill">
          {{ $t('games.homestead.dev.skillSave') }}
        </el-button>
      </div>
    </section>

    <!-- 工具阶数 / 强化 / 磨损 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.toolTitle') }}</h4>
      <div class="hs-dev-row">
        <el-select
          v-model="form.toolCode"
          class="hs-dev-select"
          filterable
          :teleported="!isFullscreen"
          :placeholder="$t('games.homestead.dev.toolLabel')"
          @change="onToolPick"
        >
          <el-option
            v-for="row in tools"
            :key="row.code"
            :value="row.code"
            :label="(row.hand ? $t('games.homestead.dev.handTag') + ' · ' : '') + row.name"
          />
        </el-select>
        <label class="hs-dev-label">{{ $t('games.homestead.dev.tierLabel', { max: tierMax }) }}</label>
        <el-input-number v-model="form.tier" :min="0" :max="tierMax" controls-position="right" />
        <label class="hs-dev-label">{{ $t('games.homestead.dev.enhanceLabel') }}</label>
        <el-input-number v-model="form.enhance" :min="0" :max="20" controls-position="right" />
        <label class="hs-dev-label">{{ $t('games.homestead.dev.wearLabel') }}</label>
        <el-input-number v-model="form.toolWear" :min="0" :step="100" controls-position="right" />
      </div>
      <div class="hs-dev-row">
        <el-button type="primary" size="small" plain :disabled="busy || !form.toolCode" @click="saveTool">
          {{ $t('games.homestead.dev.toolSave') }}
        </el-button>
      </div>
    </section>

    <!-- 发放装备 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.gearTitle') }}</h4>
      <div class="hs-dev-row">
        <el-select
          v-model="form.gearCode"
          class="hs-dev-select"
          filterable
          :teleported="!isFullscreen"
          :placeholder="$t('games.homestead.dev.gearLabel')"
        >
          <el-option v-for="row in gears" :key="row.code" :value="row.code" :label="row.name" />
        </el-select>
        <el-select
          v-model="form.quality"
          class="hs-dev-select is-narrow"
          :teleported="!isFullscreen"
          :placeholder="$t('games.homestead.dev.qualityLabel')"
        >
          <el-option v-for="row in rarities" :key="row.code" :value="row.code" :label="row.name" />
        </el-select>
        <label class="hs-dev-label">{{ $t('games.homestead.dev.enhanceLabel') }}</label>
        <el-input-number v-model="form.gearEnhance" :min="0" :max="20" controls-position="right" />
        <el-button type="primary" size="small" plain :disabled="busy || !form.gearCode" @click="submitGear">
          {{ $t('games.homestead.dev.gearGrant') }}
        </el-button>
      </div>
    </section>

    <!-- 初始化存档:清空本账号全部小院数据,回到什么也没有的初始玩家 -->
    <section class="hs-dev-section">
      <h4>{{ $t('games.homestead.dev.resetTitle') }}</h4>
      <p class="hs-dev-note">{{ $t('games.homestead.dev.resetHint') }}</p>
      <div class="hs-dev-row">
        <el-button type="danger" size="small" plain :disabled="busy" @click="resetSave">
          {{ $t('games.homestead.dev.resetButton') }}
        </el-button>
      </div>
    </section>
  </el-dialog>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'

const props = defineProps({
  modelValue: null,
  busy: null,
  isFullscreen: null,
  compact: null,
  coins: null,
  points: null,
  maxLevel: null,
  items: null,
  skills: null,
  tools: null,
  gears: null,
  rarities: null,
  setItem: null,
  setWallet: null,
  setSkill: null,
  setTool: null,
  grantGear: null,
  reset: null,
})
const emit = defineEmits(['update:modelValue'])
const { t: tr } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': { reset: '重置今日行舟次数', add: '增加渡贝', done: '今日可再启航 1 次，当前棋局保留', added: '已增加 {n} 枚渡贝' },
    en: {
      reset: 'Reset daily voyage',
      add: 'Add shells',
      done: 'One departure available today. Current board preserved.',
      added: 'Added {n} shells',
    },
  },
})
const { t } = useI18n({ useScope: 'global' })
const shells = ref(100)
async function changeVoyage(reset) {
  const n = shells.value
  if (await props.setWallet?.(undefined, undefined, reset ? { resetVoyage: true } : { addShells: n }))
    ElMessage.success(reset ? tr('done') : tr('added', { n }))
}

const form = reactive({
  itemCode: '',
  qty: 0,
  coins: null,
  points: null,
  skillCode: '',
  level: 1,
  xp: 0,
  toolCode: '',
  tier: 0,
  enhance: 0,
  toolWear: 0,
  gearCode: '',
  quality: '',
  gearEnhance: 0,
})

const tierMax = ref(9)

/** 打开时把各栏回填成当前存档值,少改几次 */
function fillFromSave() {
  const item = (props.items || [])[0]
  form.itemCode = item?.code || ''
  form.qty = item?.qty || 0
  form.coins = props.coins
  form.points = props.points
  const skill = (props.skills || [])[0]
  form.skillCode = skill?.code || ''
  form.level = skill?.level || 1
  form.xp = skill?.xp || 0
  const tool = (props.tools || [])[0]
  form.toolCode = tool?.code || ''
  form.tier = tool?.tier || 0
  form.enhance = tool?.enhance || 0
  form.toolWear = tool?.wear || 0
  tierMax.value = tool?.hand ? 3 : 9
  form.gearCode = (props.gears || [])[0]?.code || ''
  form.quality = (props.rarities || [])[0]?.code || ''
  form.gearEnhance = 0
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) fillFromSave()
  },
)

function onItemPick(code) {
  form.qty = (props.items || []).find((row) => row.code === code)?.qty || 0
}

function onSkillPick(code) {
  const row = (props.skills || []).find((one) => one.code === code)
  form.level = row?.level || 1
  form.xp = row?.xp || 0
}

function onToolPick(code) {
  const row = (props.tools || []).find((one) => one.code === code)
  form.tier = row?.tier || 0
  form.enhance = row?.enhance || 0
  form.toolWear = row?.wear || 0
  tierMax.value = row?.hand ? 3 : 9
}

async function saveItem() {
  if (await props.setItem?.(form.itemCode, form.qty)) ElMessage.success(t('games.homestead.dev.saved'))
}

async function saveWallet() {
  if (await props.setWallet?.(form.coins, form.points)) ElMessage.success(t('games.homestead.dev.saved'))
}

async function saveSkill() {
  if (await props.setSkill?.(form.skillCode, form.level, form.xp)) ElMessage.success(t('games.homestead.dev.saved'))
}

async function saveTool() {
  if (await props.setTool?.(form.toolCode, form.tier, form.enhance, form.toolWear)) {
    ElMessage.success(t('games.homestead.dev.saved'))
  }
}

async function submitGear() {
  if (await props.grantGear?.(form.gearCode, form.quality, form.gearEnhance)) {
    ElMessage.success(t('games.homestead.dev.saved'))
  }
}

/** 初始化存档:不可撤销,先二次确认再清空 */
async function resetSave() {
  try {
    await ElMessageBox.confirm(t('games.homestead.dev.resetConfirm'), t('games.homestead.dev.resetTitle'), { type: 'warning' })
  } catch {
    return
  }
  if (await props.reset?.()) ElMessage.success(t('games.homestead.dev.resetDone'))
}
</script>

<style scoped>
.hs-dev-note {
  margin: 0 0 12px;
  font-size: 12px;
  opacity: 0.7;
}

.hs-dev-section + .hs-dev-section {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px dashed var(--el-border-color-lighter);
}

.hs-dev-section h4 {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.hs-dev-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.hs-dev-row + .hs-dev-row {
  margin-top: 8px;
}

.hs-dev-label {
  font-size: 12px;
  opacity: 0.75;
  white-space: nowrap;
}

.hs-dev-select {
  width: 220px;
}

.hs-dev-select.is-narrow {
  width: 120px;
}

.hs-dev-option-extra {
  float: right;
  margin-left: 12px;
  font-style: normal;
  opacity: 0.6;
}
</style>
