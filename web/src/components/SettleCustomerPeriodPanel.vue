<script setup lang="ts">
// 项目结算周期设置面板 (ticket 04/06): 集中在客户结算首页; 项目级默认结算周期
// (自然月/跨月/手动指定) 与连续月份预览; 保存以项目为界, 不改写已保存月份的实际期间。
import { computed, shallowRef, watch } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import {
  CYCLE_CUSTOM_DEFAULT_END,
  CYCLE_CUSTOM_DEFAULT_START,
  currentMonth,
  cycleDaysOf,
  cycleInputError,
  cyclePreviewRows,
} from '@/biz/settleCustomer'
import { saveSettleCustomerCycle, type SettleCustomerCycle, type SettleCycleType } from '@/data/settleCustomer'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  project: string
  cycle: SettleCustomerCycle | null
}>()
const emit = defineEmits<{ 'cycle-saved': [cycle: SettleCustomerCycle] }>()

const expanded = shallowRef(false)
const cycleType = shallowRef<SettleCycleType>('monthly')
const cycleTypeModel = computed({
  get: () => cycleType.value,
  set: (v: string) => {
    cycleType.value = v === 'custom' || v === 'manual' ? v : 'monthly'
    if (cycleType.value === 'custom') {
      if (startDay.value == null) startDay.value = CYCLE_CUSTOM_DEFAULT_START
      if (endDay.value == null) endDay.value = CYCLE_CUSTOM_DEFAULT_END
    }
  },
})
const cycleTypeOptions = [
  { v: 'monthly', t: '自然月结' },
  { v: 'custom', t: '跨月' },
  { v: 'manual', t: '手动指定' },
]
const startDay = shallowRef<number | null>(null)
const endDay = shallowRef<number | null>(null)
const cycleBusy = shallowRef(false)
const cycleErr = shallowRef('')

watch(() => props.project, () => {
  expanded.value = false
  cycleErr.value = ''
})

watch(() => props.cycle, (c) => {
  const type = c?.type ?? 'monthly'
  cycleType.value = type === 'custom' || type === 'manual' ? type : 'monthly'
  startDay.value = c?.startDay ?? null
  endDay.value = c?.endDay ?? null
}, { immediate: true })

const previewMonth = currentMonth()
const previewRows = computed(() => cyclePreviewRows(
  cycleType.value, startDay.value, endDay.value, previewMonth, 3,
))
const previewTextOf = (r: { startOn: string; endOn: string }): string =>
  (r.startOn && r.endOn ? `${r.startOn} ~ ${r.endOn}` : '手动指定（不预填日期）')

async function saveCycle(): Promise<void> {
  const err = cycleInputError(cycleType.value, startDay.value, endDay.value)
  if (err) {
    cycleErr.value = err
    return
  }
  cycleErr.value = ''
  if (cycleBusy.value) return
  cycleBusy.value = true
  const days = cycleDaysOf(cycleType.value, startDay.value, endDay.value)
  const box: { cycle: SettleCustomerCycle | null } = { cycle: null }
  const ok = await submitWithToast(async () => {
    box.cycle = await saveSettleCustomerCycle({
      project: props.project,
      type: cycleType.value,
      startDay: days.startDay,
      endDay: days.endDay,
    })
  }, '项目结算周期已保存')
  cycleBusy.value = false
  if (ok && box.cycle) {
    expanded.value = false
    emit('cycle-saved', box.cycle)
  }
}

function dayValue(e: Event): number | null {
  const raw = (e.target as HTMLInputElement).value
  if (raw.trim() === '') return null
  const n = Number(raw)
  return Number.isFinite(n) ? n : null
}
</script>

<template>
  <SettleModalCard
    v-model:expanded="expanded"
    tone="plain"
    collapsible
    hide-toggle-label
    :force-body="!!cycleErr"
    header-class="flex-wrap gap-y-1.5"
    body-class="px-3.5 py-2.5"
  >
    <template #header>
      <span class="font-semibold text-ink">客户结算周期</span>
      <span class="badge">{{ cycle?.label || '自然月结' }}</span>
      <div
        class="flex flex-wrap items-center gap-x-2 gap-y-1 text-[11.5px] text-ink-3"
        aria-label="连续月份预览"
      >
        <span>连续月份预览</span>
        <span
          v-for="r in previewRows"
          :key="r.month"
          class="badge"
        >{{ r.month }}：{{ previewTextOf(r) }}</span>
      </div>
      <button
        type="button"
        class="btn xs ml-auto shrink-0 print:hidden"
        @click.stop="expanded = !expanded"
      >
        {{ expanded ? '收起' : '修改周期' }}
      </button>
    </template>

    <div class="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-2">
      <OaSelect
        v-model="cycleTypeModel"
        class="iw-s"
        size="md"
        :options="cycleTypeOptions"
        aria-label="结算周期"
      />
      <template v-if="cycleType === 'custom'">
        <input
          class="inp h-8 w-[72px] text-[12.5px]"
          type="number"
          min="1"
          max="31"
          aria-label="周期起始日"
          :value="startDay ?? ''"
          @input="startDay = dayValue($event)"
        >
        <span>日至</span>
        <input
          class="inp h-8 w-[72px] text-[12.5px]"
          type="number"
          min="1"
          max="31"
          aria-label="周期结束日"
          :value="endDay ?? ''"
          @input="endDay = dayValue($event)"
        >
        <span>日</span>
      </template>
      <button
        type="button"
        class="btn primary xs"
        :disabled="cycleBusy"
        @click="saveCycle"
      >
        {{ cycleBusy ? '保存中…' : '保存周期' }}
      </button>
      <span
        v-if="cycleErr"
        class="text-[12px] font-semibold text-down"
      >{{ cycleErr }}</span>
    </div>
  </SettleModalCard>
</template>
