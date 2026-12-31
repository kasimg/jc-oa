<script setup lang="ts">
import { computed, markRaw } from 'vue'
import { CircleCheck, Clock, Wallet } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { fundByType, type PayTodoRow } from '@/data/settles'
import { moneyMax as money0 } from '@/utils/format'

const props = defineProps<{ rows: PayTodoRow[] }>()

const fundTypes = computed(() => fundByType(props.rows))
const fundCards = computed(() => {
  const t = fundTypes.value[fundTypes.value.length - 1]
  return { total: t?.total ?? 0, count: t?.count ?? 0, paid: t?.paid ?? 0, due: t?.due ?? 0 }
})
const fundStrip = computed<KpiStripItem[]>(() => [
  { label: '付款总额', value: money0(fundCards.value.total), unit: '元', subs: [`${fundCards.value.count} 笔`], icon: markRaw(Wallet) },
  { label: '已付', value: money0(fundCards.value.paid), unit: '元', icon: markRaw(CircleCheck), iconSoft: 'bg-accent-soft-2', iconText: 'text-accent-2' },
  { label: '待付', value: money0(fundCards.value.due), unit: '元', icon: markRaw(Clock), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
])
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="fundStrip"
  />
</template>
