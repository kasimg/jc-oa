<script setup lang="ts">
import { computed, markRaw } from 'vue'
import { AlertTriangle, Clock, Download } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { centsSum } from '@/biz/money'
import { INV_DEDUCTS, PAY_STATES } from '@/biz/state-texts.gen'
import type { InInvRow } from '@/data/settles'
import { money } from '@/utils/format'

const props = defineProps<{ rows: InInvRow[] }>()

const invSum = computed(() => centsSum(props.rows.map((r) => r.amount)))
const invRed = computed(() => props.rows.filter((r) => r.amount < 0 || r.pay === PAY_STATES.reversed).length)
const invPending = computed(() => props.rows.filter((r) => r.deduct === INV_DEDUCTS.pending).length)

const invStrip = computed<KpiStripItem[]>(() => [
  { label: '进项发票', value: props.rows.length, unit: '张', subs: [`${money(invSum.value)} 元`], icon: markRaw(Download) },
  { label: '红冲', value: invRed.value, unit: '张', icon: markRaw(AlertTriangle), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
  { label: '待认证', value: invPending.value, unit: '张', icon: markRaw(Clock), iconSoft: 'bg-accent-soft-2', iconText: 'text-accent-2' },
])
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="invStrip"
  />
</template>
