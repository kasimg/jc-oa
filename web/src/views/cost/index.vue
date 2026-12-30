<script setup lang="ts">
// 成本管理 (/cost) — B3 裁决的财务组独立页（F92）；视图本体 = FinCostPanel
// 页骨架 = 无签页: PageHeader 标题右动作 (页面模板统一线刀6: ToolRow 退役);
// 导出钮归页壳, 粒度/期间筛选与导出数据源仍住面板 (面板 defineExpose exportCsv)
import { shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import FinCostPanel from '@/components/FinCostPanel.vue'
import FinExpensePanel from '@/components/FinExpensePanel.vue'

/** 面板导出把手 */
interface CostPanelHandle { exportCsv: () => void }
const panel = shallowRef<CostPanelHandle | null>(null)
</script>

<template>
  <div>
    <PageHeader
      class="mb-[18px]"
      title="成本管理"
    >
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀6: ToolRow 退役, 词面/class/图标/把手链原样) -->
      <button
        class="btn"
        @click="panel?.exportCsv()"
      >
        <Download class="h-4 w-4" /> 导出
      </button>
    </PageHeader>

    <FinCostPanel ref="panel" />
    <FinExpensePanel />
  </div>
</template>
