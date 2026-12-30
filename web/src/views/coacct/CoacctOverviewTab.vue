<script setup lang="ts">
// 公司账户「概览」签 (页面模板统一线刀4 抽子件, 照 views/supplier/SupplierOverviewTab 先例):
// 概览 = 看板形态 —— KpiStrip (本页三格纯展示, 无 jump 不跳签)。
// 抽出动因: 页面文件 KpiStrip 与数据签表格壳 (ListPane/OaTable) 共现会触发 page.kanban-tab 误咬;
// 概览独立成件后页面骨架与数据签各自干净。内容逐字搬自 coacct/index.vue, 零视觉改动
// (SRC 概览是 grid g-4 放三张卡、第四格留空, KPI 数字卡已收编 KpiStrip 单源)。
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'

defineProps<{
  /** 指标格 (页面按账户台账现算: 账户总数/普通账户/还款账户) */
  kpis: KpiStripItem[]
}>()
</script>

<template>
  <KpiStrip :items="kpis" />
</template>
