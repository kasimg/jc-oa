<script setup lang="ts">
import { computed } from 'vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { BANK_FLOWS, danglingAlerts, flowStats, writeOffCandidates } from '@/data/banks'
import { RECON_STATES } from '@/biz/state-texts.gen'
import { money } from '@/utils/format'

const st = computed(() => flowStats())
const alerts = computed(() => danglingAlerts())
const doneCount = computed(() => BANK_FLOWS.filter((f) => f.state === RECON_STATES.written).length)
const pendingCandidates = computed(() => BANK_FLOWS.filter((f) => f.state === RECON_STATES.toWrite && writeOffCandidates(f).length > 0))
const pendingWithCandidates = computed(() => pendingCandidates.value.length)
const pendingWithCandidatesAmount = computed(() => pendingCandidates.value.reduce((s, f) => s + f.amount, 0))

const statItems = computed<KpiStripItem[]>(() => [
  { label: '待核销（有候选）', value: pendingWithCandidates.value, subs: [money(pendingWithCandidatesAmount.value)] },
  { label: '未归类池', value: st.value.unsortedCount },
  { label: '核销悬空告警', value: alerts.value.length, tone: 'down' },
  { label: '已核销', value: doneCount.value },
])
</script>

<template>
  <KpiStrip :items="statItems" />
</template>
