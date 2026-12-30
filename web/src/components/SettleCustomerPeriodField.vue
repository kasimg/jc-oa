<script setup lang="ts">
// 客户结算当月期间字段 (ticket 06): 自然月/跨月默认只读展示实际或预计期间, 手动指定输入起止日期;
// 「调整期间」可改当月日期并标识已调整、恢复默认或取消调整; 只影响本次起止日期, 不改变归属月与项目周期。
import { computed, shallowRef } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import { cyclePeriodOf, isPeriodAdjusted } from '@/biz/settleCustomer'
import type { SettleCustomerCycle, SettleCustomerPeriod } from '@/data/settleCustomer'

const props = defineProps<{
  month: string
  cycle: SettleCustomerCycle | null | undefined
  existing: SettleCustomerPeriod | null
}>()
const startOn = defineModel<string>('startOn', { default: '' })
const endOn = defineModel<string>('endOn', { default: '' })

const adjusting = shallowRef(false)
const snapshot = shallowRef({ startOn: '', endOn: '' })

const cycleType = computed(() => props.cycle?.type ?? 'monthly')
const isManual = computed(() => cycleType.value === 'manual')
const defaultPeriod = computed(() => cyclePeriodOf(
  cycleType.value, props.cycle?.startDay, props.cycle?.endDay, props.month,
))
const showInputs = computed(() => isManual.value || adjusting.value)
const legacyMissing = computed(() => !!props.existing && !props.existing.startOn && !props.existing.endOn
  && !startOn.value && !endOn.value)
const adjusted = computed(() => isPeriodAdjusted(startOn.value, endOn.value, defaultPeriod.value))
const periodText = computed(() => (startOn.value && endOn.value ? `${startOn.value} ~ ${endOn.value}` : ''))
const periodLabel = computed(() => (props.existing ? '实际期间' : '预计期间'))

function enterAdjust(): void {
  snapshot.value = { startOn: startOn.value, endOn: endOn.value }
  adjusting.value = true
}
function cancelAdjust(): void {
  startOn.value = snapshot.value.startOn
  endOn.value = snapshot.value.endOn
  adjusting.value = false
}
function restoreDefault(): void {
  if (!defaultPeriod.value) return
  startOn.value = defaultPeriod.value.startOn
  endOn.value = defaultPeriod.value.endOn
}
</script>

<template>
  <div
    class="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12.5px] text-ink-2"
    aria-label="当月期间"
  >
    <span class="font-semibold text-ink">期间</span>
    <template v-if="showInputs">
      <OaDateField
        v-model="startOn"
        aria-label="开始日期"
        class="inp h-9"
      />
      <span>至</span>
      <OaDateField
        v-model="endOn"
        aria-label="结束日期"
        class="inp h-9"
      />
      <template v-if="!isManual">
        <button
          type="button"
          class="btn xs"
          @click="restoreDefault"
        >
          恢复默认
        </button>
        <button
          type="button"
          class="btn xs"
          @click="cancelAdjust"
        >
          取消调整
        </button>
      </template>
    </template>
    <template v-else>
      <template v-if="legacyMissing">
        <span class="badge warn">期间待核实</span>
      </template>
      <template v-else>
        <span>{{ periodLabel }}</span>
        <span class="font-semibold text-ink">{{ periodText || '—' }}</span>
      </template>
      <button
        type="button"
        class="btn xs"
        @click="enterAdjust"
      >
        调整期间
      </button>
    </template>
    <span
      v-if="legacyMissing && showInputs"
      class="badge warn"
    >期间待核实</span>
    <span
      v-if="adjusted"
      class="badge warn"
    >已调整</span>
  </div>
</template>
