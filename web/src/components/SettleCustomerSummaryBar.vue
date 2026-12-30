<script setup lang="ts">
import { computed } from 'vue'
import { money } from '@/utils/format'

const props = defineProps<{
  isGross: boolean
  total: number
  amount: number
  scaled: number
  bonusText: string
  supplierTotal: number
  pendingTotal: number
  totalDiff: number | null
  hasApply: boolean
  hasView: boolean
  savedMonthTotal?: number | null
}>()

const diffText = computed(() => {
  const n = props.totalDiff
  return n === null ? '' : `${n > 0 ? '+' : ''}${money(n)}`
})
</script>

<template>
  <div
    class="flex flex-wrap items-center gap-x-5 gap-y-1 rounded border border-line bg-panel-2 px-3 py-2 text-[13px] text-ink-2"
  >
    <span
      v-if="savedMonthTotal != null"
      class="font-semibold text-ink"
    >最终客户合计：<b>{{ money(savedMonthTotal) }}</b> 元</span>
    <span v-else-if="isGross">含税总额：<b class="text-ink">{{ money(total) }}</b> 元</span>
    <template v-else-if="hasView">
      <span>客户金额：<b class="text-ink">{{ money(amount) }}</b> 元</span>
      <span>×系数后：<b class="text-ink">{{ money(scaled) }}</b> 元</span>
      <span>奖惩：<b class="text-ink">{{ bonusText }}</b> 元</span>
      <span class="font-semibold text-ink">最终客户合计：<b>{{ money(total) }}</b> 元</span>
    </template>
    <span
      v-else
      class="font-semibold text-ink"
    >客户合计：未结算</span>
    <template v-if="hasApply">
      <span>供应商合计：<b class="text-ink">{{ money(supplierTotal) }}</b> 元</span>
      <span v-if="pendingTotal > 0">待结算（审批中）：<b class="text-ink">{{ money(pendingTotal) }}</b> 元</span>
      <span v-if="totalDiff !== null">差额：<b class="text-ink">{{ diffText }}</b> 元</span>
      <span
        v-else
        class="text-ink-2"
      >差额：—</span>
    </template>
  </div>
</template>
