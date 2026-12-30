<script setup lang="ts">
// 供应商详情 · 概览签 (页面模板统一线刀3 抽子件, 照 views/customer/CustomerOverviewTab 先例):
// 概览 = 看板形态 —— KpiStrip (格可点跳签) + SupplierProfileTab (KvGrid 两节信息卡 + 基地展示右栏)。
// 抽出动因: 页面文件 KpiStrip 与数据签表格壳 (ListPane/OaTable) 共现会触发 page.kanban-tab 误咬;
// 概览独立成件后页面骨架与数据签各自干净。内容逐字搬自 supplier/index.vue, 零视觉改动。
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import SupplierProfileTab from '@/components/SupplierProfileTab.vue'
import type { PaneJump } from '@/composables/usePaneJump'
import type { Supplier } from '@/data/suppliers'

defineProps<{
  /** 指标格 (页面按供应商现算; 带 jump 的格可点跳签) */
  kpis: KpiStripItem[]
  /** 主档行 (信息卡与右栏由 SupplierProfileTab 吃 rec 渲染) */
  rec: Supplier
}>()

const emit = defineEmits<{ pick: [jump: PaneJump] }>()
</script>

<template>
  <KpiStrip
    :items="kpis"
    @pick="emit('pick', $event)"
  />
  <SupplierProfileTab :rec="rec" />
</template>
