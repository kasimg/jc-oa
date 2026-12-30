<script setup lang="ts">
// 转正管理 KPI 概览带 (样式漏网清剿刀A): 从 personnelprobation/index.vue 抽出 —— 列表页的
// KPI 概览与两张名单表 (ListPane) 分文件, 消 page.kanban-tab「KpiStrip 与表格壳同文件共现」初筛。
// 四格口径原样吃 data/personnelFlows 的 PROBATION_STATS。
import { AlarmClock } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import { PROBATION_STATS } from '@/data/personnelFlows'
</script>

<template>
  <KpiStrip
    :items="[
      { label: '全部待转正', value: PROBATION_STATS.total },
      { label: '超期未转正', value: PROBATION_STATS.overdue, tone: PROBATION_STATS.overdue > 0 ? 'down' : '' },
      { label: '今日待转正', value: PROBATION_STATS.dueToday, icon: AlarmClock },
      { label: '30日内待转正', value: PROBATION_STATS.within30 },
    ]"
  />
</template>