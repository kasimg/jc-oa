<script setup lang="ts">
// 成本管理 (/cost) — B3 裁决的财务组独立页（F92）；视图本体 = FinCostPanel
// 页骨架 = 无签页: PageHeader 标题右动作 (页面模板统一线刀6: ToolRow 退役);
// 导出钮归页壳, 粒度/期间筛选与导出数据源仍住面板 (面板 defineExpose exportCsv)
import { computed, shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import FinCostPanel from '@/components/FinCostPanel.vue'
import FinExpensePanel from '@/components/FinExpensePanel.vue'

/** 面板导出把手 */
interface CostPanelHandle { exportCsv: () => void }
const panel = shallowRef<CostPanelHandle | null>(null)

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'export',
    label: '导出',
    icon: Download,
    onClick: () => { panel.value?.exportCsv() },
  },
]))
</script>

<template>
  <div>
    <PageHeader
      class="mb-[18px]"
      title="成本管理"
    />

    <FinCostPanel ref="panel" />
    <FinExpensePanel />
  </div>
</template>
