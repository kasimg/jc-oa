<script setup lang="ts">
// 离职管理 KPI 概览带 (样式漏网清剿刀A): 从 personneldeparture/index.vue 抽出 —— 列表页的
// KPI 概览与两签名单表 (ListPane) 分文件, 消 page.kanban-tab「KpiStrip 与表格壳同文件共现」初筛。
// 指标口径原样吃 data/personnelFlows 的 DEPARTURE_STATS (待离职四格 / 已离职一格)。
import KpiStrip from '@/components/KpiStrip.vue'
import { DEPARTURE_STATS } from '@/data/personnelFlows'

defineProps<{ tab: 'pending' | 'left' }>()
</script>

<template>
  <KpiStrip
    v-if="tab === 'pending'"
    :items="[
      { label: '全部待离职', value: DEPARTURE_STATS.pending },
      { label: '超期未离职', value: DEPARTURE_STATS.overdue, tone: DEPARTURE_STATS.overdue > 0 ? 'down' : '' },
      { label: '今日待离职', value: DEPARTURE_STATS.dueToday },
      { label: '30日内待离职', value: DEPARTURE_STATS.within30 },
    ]"
  />
  <KpiStrip
    v-else
    :items="[{ label: '已离职', value: DEPARTURE_STATS.left }]"
  />
</template>