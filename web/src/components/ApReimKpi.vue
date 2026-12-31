<script setup lang="ts">
import { computed, markRaw } from 'vue'
import { Wallet } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { centsSum } from '@/biz/money'
import { BILL_KEYS, REIM_STATES } from '@/biz/state-texts.gen'
import type { Reimbursement } from '@/data/reimbursements'
import { moneyMax as money0 } from '@/utils/format'

const props = defineProps<{ rows: Reimbursement[] }>()

// 统计带口径 = 全量报销单，不随搜索/状态筛选变
const reimStrip = computed<KpiStripItem[]>(() => {
  const rows = props.rows
  const sum = (rs: typeof rows): number => centsSum(rs.map((r) => r.amount))
  const wait = rows.filter((r) => r.state === BILL_KEYS.pay)
  return [
    { label: '本期报销合计', value: money0(sum(rows)), unit: '元', subs: [`${rows.length} 笔`], icon: markRaw(Wallet) },
    { label: '待打款', value: money0(sum(wait)), unit: '元', subs: [`${wait.length} 笔已批待付`], icon: markRaw(Wallet), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
    { label: '已付款', value: money0(sum(rows.filter((r) => r.state === REIM_STATES.paid))), unit: '元', icon: markRaw(Wallet), iconSoft: 'bg-info-soft', iconText: 'text-info' },
  ]
})
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="reimStrip"
  />
</template>
