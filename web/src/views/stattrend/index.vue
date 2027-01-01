<script setup lang="ts">
// 入离趋势 /stattrend — 统计分析五子页之三
// 吃 data/personnelStatistics 的 24 月趋势窗口, 本页展示最近 12 个自然月:
// 逐月入职/离职两张柱状卡 (ChartCard+ColChart) + 逐月明细表 + 合计/月均。入职按 hire_date、离职按已确认离职单 leave_date, 月桶已由后端补零。
import { computed, shallowRef } from 'vue'
import { CalendarRange, TrendingDown, TrendingUp } from 'lucide-vue-next'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import PageHeader from '@/components/PageHeader.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import MonthlyDetailPanel from './MonthlyDetailPanel.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  PERSONNEL_STATISTICS, ensureStatisticsBoot, resetStatisticsBoot, trendTotals,
} from '@/data/personnelStatistics'
import { intFmt } from '@/utils/format'

const loading = shallowRef(true)
// KeepAlive 全缓存: 首启与每次露面都重拉 (reset 作废单飞备忘再 boot), 不另挂 onMounted 双触发;
// 露面重拉期间旧柱保持展示, 落位即换。
async function load(): Promise<void> {
  resetStatisticsBoot()
  try {
    await ensureStatisticsBoot()
  } finally {
    loading.value = false
  }
}
useKeepAliveRefresh(() => void load())

const points = computed(() => PERSONNEL_STATISTICS.dashboard.hireLeaveTrend.slice(-12))
const totals = computed(() => trendTotals(points.value))
const months = computed(() => points.value.length)

function monthLabel(m: string): string {
  return /^\d{4}-\d{2}$/.test(m) ? `${Number(m.slice(5))}月` : m
}
// 图表族单卡一图: 入职/离职各一张 ColChart (原手拼双柱同轴 → 两卡, 逐月值 1:1)
const hireRows = computed(() => points.value.map((p) => ({ label: monthLabel(p.month), value: p.hireCount })))
const leaveRows = computed(() => points.value.map((p) => ({ label: monthLabel(p.month), value: p.leaveCount })))
function avg(total: number): string {
  return months.value ? (total / months.value).toFixed(1) : '0.0'
}
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="统计分析" />

    <DataLoadBanner
      tag="personnelStatistics"
      :retry="ensureStatisticsBoot"
    />

    <div
      v-if="loading"
      class="card px-4 py-10 text-center text-[12.5px] text-ink-3"
    >
      正在读取统计…
    </div>

    <template v-else>
      <KpiStrip
        :items="[
          {
            label: '12 个月入职',
            value: intFmt(totals.hire),
            icon: TrendingUp,
            iconSoft: 'bg-up-soft',
            iconText: 'text-up',
            subs: [`月均 ${avg(totals.hire)} 人`],
          },
          {
            label: '12 个月离职',
            value: intFmt(totals.leave),
            icon: TrendingDown,
            iconSoft: 'bg-down-soft',
            iconText: 'text-down',
            subs: [`月均 ${avg(totals.leave)} 人`],
          },
          { label: '净增', value: intFmt(totals.hire - totals.leave), tone: totals.hire - totals.leave >= 0 ? 'up' : 'down' },
          {
            label: '统计窗口',
            value: `${points[0]?.month || '—'} 起`,
            icon: CalendarRange,
            subs: [`至 ${points.at(-1)?.month || '—'}`],
          },
        ]"
      />

      <!-- 逐月入职 / 离职 (手拼图卡 → ChartCard+ColChart 单卡一图) -->
      <PaneRow template="half">
        <ChartCard title="逐月入职">
          <ColChart
            :rows="hireRows"
            empty="还没有趋势数据。"
          />
        </ChartCard>
        <ChartCard title="逐月离职">
          <ColChart
            :rows="leaveRows"
            empty="还没有趋势数据。"
          />
        </ChartCard>
      </PaneRow>

      <!-- 逐月明细 (子件 MonthlyDetailPanel: 表格归列表签, 看板只留 KpiStrip + 图表卡) -->
      <MonthlyDetailPanel
        :points="points"
        :totals="totals"
      />
    </template>
  </div>
</template>
