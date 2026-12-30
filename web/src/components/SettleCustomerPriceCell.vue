<script setup lang="ts">
// 客户结算单价单元格 (工单 03): 纵向布局 — 单价输入占满整列宽度, 曾调价按钮横排不换行置于下方右对齐;
// 未按明细录入 (gross) 显示占位.
import SettlePriceHistoryHint from '@/components/SettlePriceHistoryHint.vue'
import type { SettleCustomerLine } from '@/data/settleCustomer'
import type { PricingHistoryRow } from '@/data/pricingHistory'

defineProps<{
  line: SettleCustomerLine
  gross: boolean
  value: string
  changes: PricingHistoryRow[]
}>()
const emit = defineEmits<{ input: [event: Event]; hintOpenChange: [open: boolean] }>()
</script>

<template>
  <div
    v-if="!gross"
    class="flex flex-col items-end gap-1"
  >
    <input
      class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
      type="number"
      step="any"
      aria-label="AR"
      placeholder="价未定"
      :value="value"
      @input="emit('input', $event)"
    >
    <SettlePriceHistoryHint
      :line="line"
      :changes="changes"
      :settle-price="value"
      @open-change="emit('hintOpenChange', $event)"
    />
  </div>
  <template v-else>
    —
  </template>
</template>
