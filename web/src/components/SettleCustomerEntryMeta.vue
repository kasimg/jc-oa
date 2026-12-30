<script setup lang="ts">
// 客户结算明细录入元信息 (ticket 06): 当月期间字段 + 录入方式/含税总额 + 更正原因 + 结算说明;
// 自明细抽屉抽出, 避免明细抽屉同时出现 OaSelect 与 OaTable 触发手拼筛选守卫并守单文件行数。
import { computed } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import SettleCustomerPeriodField from '@/components/SettleCustomerPeriodField.vue'
import type { SettleCustomerCycle, SettleCustomerPeriod } from '@/data/settleCustomer'

const props = defineProps<{
  month: string
  cycle: SettleCustomerCycle | null | undefined
  existing: SettleCustomerPeriod | null
  editingId: string
}>()
const startOn = defineModel<string>('startOn', { default: '' })
const endOn = defineModel<string>('endOn', { default: '' })
const reason = defineModel<string>('reason', { default: '' })
const mode = defineModel<'detail' | 'gross'>('mode', { default: 'detail' })
const grossTotal = defineModel<string | number>('grossTotal', { default: '' })
const remark = defineModel<string>('remark', { default: '' })

const modeOptions = [
  { v: 'detail', t: '按明细' },
  { v: 'gross', t: '含税总额' },
]
const modeModel = computed({
  get: () => mode.value,
  set: (v: string) => { mode.value = v === 'gross' ? 'gross' : 'detail' },
})
</script>

<template>
  <div class="space-y-2">
    <SettleCustomerPeriodField
      v-model:start-on="startOn"
      v-model:end-on="endOn"
      :month="props.month"
      :cycle="props.cycle"
      :existing="props.existing"
    />
    <div class="flex flex-wrap items-end gap-3 text-[12.5px]">
      <label class="flex flex-col gap-1">
        <span class="font-semibold text-ink-2">录入方式</span>
        <OaSelect
          v-model="modeModel"
          class="iw-s"
          size="md"
          :options="modeOptions"
          aria-label="录入方式"
        />
      </label>
      <label
        v-if="mode === 'gross'"
        class="flex flex-col gap-1"
      >
        <span class="font-semibold text-ink-2">含税总额</span>
        <input
          v-model="grossTotal"
          class="inp h-9 iw-m text-right"
          type="number"
          step="0.01"
          min="0"
          placeholder="客户确认金额"
          aria-label="含税总额"
        >
      </label>
      <label
        v-if="props.editingId"
        class="flex min-w-[220px] flex-1 flex-col gap-1"
      >
        <span class="font-semibold text-ink-2">更正原因</span>
        <input
          v-model="reason"
          class="inp h-9 text-[12.5px]"
          maxlength="200"
          placeholder="改金额/日期/归属月/系数/奖惩必填"
          aria-label="更正原因"
        >
      </label>
    </div>
    <label class="flex flex-col gap-1 text-[12.5px]">
      <span class="font-semibold text-ink-2">结算说明</span>
      <input
        v-model="remark"
        class="inp h-9 text-[12.5px]"
        maxlength="500"
        placeholder="选填"
        aria-label="结算说明"
      >
    </label>
  </div>
</template>
