<script setup lang="ts">
// 财务看板 (/finboard) — B3 裁决的财务组独立页（F93）；视图本体 = FinBoardPanel
// 页骨架 = 无签页: PageHeader 标题右动作 (页面模板统一线刀6: ToolRow 退役);
// 导出钮归页壳, 粒度/口径/期间筛选与导出数据源仍住面板 (面板 defineExpose exportBoardCsv)
import { computed, shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import FinBoardPanel from '@/components/FinBoardPanel.vue'

/** 面板导出把手 */
interface BoardPanelHandle { exportBoardCsv: () => void }
const panel = shallowRef<BoardPanelHandle | null>(null)

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'export',
    label: '导出',
    icon: Download,
    onClick: () => { panel.value?.exportBoardCsv() },
  },
]))
</script>

<template>
  <div>
    <PageHeader
      class="mb-[18px]"
      title="财务看板"
    />

    <FinBoardPanel ref="panel" />
  </div>
</template>
