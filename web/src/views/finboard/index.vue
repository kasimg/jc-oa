<script setup lang="ts">
// 财务看板 (/finboard) — B3 裁决的财务组独立页（F93）；视图本体 = FinBoardPanel
// 页骨架 = 无签页: PageHeader 标题右动作 (页面模板统一线刀6: ToolRow 退役);
// 导出钮归页壳, 粒度/口径/期间筛选与导出数据源仍住面板 (面板 defineExpose exportBoardCsv)
import { shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import FinBoardPanel from '@/components/FinBoardPanel.vue'

/** 面板导出把手 */
interface BoardPanelHandle { exportBoardCsv: () => void }
const panel = shallowRef<BoardPanelHandle | null>(null)
</script>

<template>
  <div>
    <PageHeader
      class="mb-[18px]"
      title="财务看板"
    >
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀6: ToolRow 退役, 词面/class/图标/把手链原样) -->
      <button
        class="btn"
        @click="panel?.exportBoardCsv()"
      >
        <Download class="h-4 w-4" /> 导出
      </button>
    </PageHeader>

    <FinBoardPanel ref="panel" />
  </div>
</template>
