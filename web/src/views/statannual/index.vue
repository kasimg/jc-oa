<script setup lang="ts">
// 年度分析 /statannual — 统计分析五子页之四
// 吃 data/personnelStatistics 的 24 月窗口, 按自然年切片: 12 个月桶 + 年度合计/净增/覆盖月数。
// 窗口外的月份显示「—」而不是 0 —— 后端只对窗口内月份补零, 把窗口外读成 0 会得出「没人入职」的假结论。
import { computed, shallowRef } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import PageHeader from '@/components/PageHeader.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import AnnualDetailPanel from './AnnualDetailPanel.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  PERSONNEL_STATISTICS, ensureStatisticsBoot, resetStatisticsBoot, trendYears, yearPoints,
} from '@/data/personnelStatistics'
import { intFmt } from '@/utils/format'

const year = shallowRef(new Date().getFullYear())
const loading = shallowRef(true)
let yearInited = false
// KeepAlive 全缓存: 首启与每次露面都重拉 (reset 作废单飞备忘再 boot), 不另挂 onMounted 双触发;
// 露面重拉期间旧表保持展示, 落位即换。年度默认选最新有数年份只做一次 (用户选过不洗掉)。
async function load(): Promise<void> {
  resetStatisticsBoot()
  try {
    await ensureStatisticsBoot()
  } finally {
    loading.value = false
  }
  if (!yearInited) {
    yearInited = true
    const first = trendYears(PERSONNEL_STATISTICS.dashboard.hireLeaveTrend)[0]
    if (first !== undefined) year.value = first
  }
}
useKeepAliveRefresh(() => void load())

const points = computed(() => PERSONNEL_STATISTICS.dashboard.hireLeaveTrend)
const years = computed(() => trendYears(points.value))
// 年份选择换装 OaSelect (2026-11-05 全仓统一刀): OaSelect 值域 string, 数字模型 String 入 Number 出
// (year 判据与默认落最新有数年份的 yearInited 逻辑不动); 候选吃 24 月窗口台账, 留打字搜索
const yearOpts = computed(() => years.value.map((y) => ({ v: String(y), t: `${y} 年` })))
function onYear(v: string): void {
  year.value = Number(v)
}
const rows = computed(() => yearPoints(points.value, year.value))
const covered = computed(() => rows.value.filter((r) => r.inWindow))

const totals = computed(() => covered.value.reduce((acc, r) => ({
  hire: acc.hire + r.hireCount,
  leave: acc.leave + r.leaveCount,
}), { hire: 0, leave: 0 }))

const windowStart = computed(() => points.value[0]?.month ?? '—')
const windowEnd = computed(() => points.value.at(-1)?.month ?? '—')

useFilterRail(computed<FilterRailConfig>(() => ({
  sharedLabel: '筛选条件',
  sharedFilters: [
    {
      key: 'year',
      label: '年份',
      kind: 'select',
      value: String(year.value),
      options: yearOpts.value.length
        ? yearOpts.value.map((o) => ({ value: o.v, label: o.t }))
        : [{ value: String(year.value), label: `${year.value} 年` }],
      onUpdate: onYear,
    },
  ],
})))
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
      <!-- 年份筛选已迁入左侧 FilterRail（工单 07），内容区仅保留数据窗口只读说明 -->
      <div class="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
        <span>
          {{ year }} 年 · 数据窗口 {{ windowStart }} ~ {{ windowEnd }} · 本年覆盖 {{ covered.length }} 个月
        </span>
        <span
          v-if="!years.length"
          class="ml-auto text-[12.5px] text-ink-3"
        >
          暂无入离数据
        </span>
      </div>

      <KpiStrip
        :items="[
          { label: '年度入职', value: intFmt(totals.hire) },
          { label: '年度离职', value: intFmt(totals.leave) },
          { label: '年度净增', value: intFmt(totals.hire - totals.leave), tone: totals.hire - totals.leave >= 0 ? 'up' : 'down' },
          { label: '覆盖月数', value: `${covered.length} / 12` },
        ]"
      />

      <!-- 逐月明细 (子件 AnnualDetailPanel: 表格归列表签, 看板签只留 KpiStrip) -->
      <AnnualDetailPanel
        :year="year"
        :rows="rows"
        :totals="totals"
      />
    </template>
  </div>
</template>
