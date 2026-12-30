<script setup lang="ts">
// 客户结算单价单元格 (ticket 10): AR 输入 + 调价提示; 未按明细录入 (gross) 显示占位.
import SettlePriceHistoryHint from '@/components/SettlePriceHistoryHint.vue'
import type { SettleCustomerLine } from '@/data/settleCustomer'
import type { PricingHistoryRow } from '@/data/pricingHistory'

defineProps<{
  line: SettleCustomerLine
  gross: boolean
  value: string
  changes: PricingHistoryRow[]
}>()
const emit = defineEmits<{ input: [event: Event] }>()
</script>

<template>
  <div
    v-if="!gross"
    class="flex items-center gap-1.5"
  >
    <input
      class="inp h-9 min-w-[88px] flex-1 text-right text-[13px]"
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
    />
  </div>
  <template v-else>
    —
  </template>
</template>
