<script setup lang="ts">
// 人事报表 /statreport — 统计分析五子页之五 (人事报表基础版)
// 四张表全部由现表实时聚合 (data/personnelStatistics 同源): 部门在职人数、人员状态结构、
// 在职用工性质结构、近 12 月入离月报。不做导出/万能表格配置 —— 那是原站高阶报表能力, 本期裁剪。
import { computed, shallowRef } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import PageHeader from '@/components/PageHeader.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  PERSONNEL_STATISTICS, ensureStatisticsBoot, personTotal, resetStatisticsBoot, share, trendTotals,
} from '@/data/personnelStatistics'
import { intFmt, todayText } from '@/utils/format'

const loading = shallowRef(true)
// KeepAlive 全缓存: 首启与每次露面都重拉 (reset 作废单飞备忘再 boot), 不另挂 onMounted 双触发;
// 露面重拉期间旧表保持展示, 落位即换 (generatedAt 是本页生成时刻, 不随重拉洗)。
async function load(): Promise<void> {
  resetStatisticsBoot()
  try {
    await ensureStatisticsBoot()
  } finally {
    loading.value = false
  }
}
useKeepAliveRefresh(() => void load())

const dashboard = computed(() => PERSONNEL_STATISTICS.dashboard)
const persons = computed(() => personTotal(PERSONNEL_STATISTICS.statusCounts))
const deptTotal = computed(() => dashboard.value.deptDistribution.reduce((n, d) => n + d.count, 0))
const workTypeTotal = computed(() => dashboard.value.workTypeDistribution.reduce((n, w) => n + w.count, 0))
const trendPoints = computed(() => dashboard.value.hireLeaveTrend.slice(-12))
const totals = computed(() => trendTotals(trendPoints.value))
const generatedAt = todayText()

function net(p: { hireCount: number; leaveCount: number }): number {
  return p.hireCount - p.leaveCount
}

// ──── 四张报表 (ListPane 列表签: 无筛选一卡, 表格从卡顶开始; 只读报表前端切片统一分页, 无 actions 列;
// 合计行走 foot 插槽 —— 合计按全量数据自算不随翻页变, 组件只渲染; 空数据时不显合计 [v-if], 原空态 <p> 词面照搬 empty-text) ────

type DeptRow = (typeof PERSONNEL_STATISTICS.dashboard.deptDistribution)[number]
type StatusRow = (typeof PERSONNEL_STATISTICS.dashboard.statusDistribution)[number]
type WorkTypeRow = (typeof PERSONNEL_STATISTICS.dashboard.workTypeDistribution)[number]
type TrendRow = (typeof PERSONNEL_STATISTICS.dashboard.hireLeaveTrend)[number]

const deptPage = shallowRef(1)
const deptSize = shallowRef(20)
function deptIdOf(d: DeptRow): string {
  return d.departmentId || 'none'
}
const deptCols: OaCol<DeptRow>[] = [
  { key: 'departmentName', title: '部门', filterType: 'text', text: (d) => d.departmentName || '未挂部门' },
  { key: 'count', title: '在职人数', num: true, filterType: 'num', filterValue: (d) => d.count, sortValue: (d) => d.count, text: (d) => intFmt(d.count) },
  { key: 'share', title: '占比', num: true, filterType: 'num', filterValue: (d) => share(d.count, deptTotal.value), sortValue: (d) => d.count, text: (d) => `${share(d.count, deptTotal.value)}%` },
]
const deptHf = useTableHeaderFilter(() => dashboard.value.deptDistribution, () => deptCols)
const deptFilteredTotal = computed(() => deptHf.filteredRows.value.reduce((n, d) => n + d.count, 0))

const statusPage = shallowRef(1)
const statusSize = shallowRef(20)
const statusCols: OaCol<StatusRow>[] = [
  { key: 'workStatusText', title: '状态', filterType: 'enum' },
  { key: 'count', title: '人数', num: true, filterType: 'num', filterValue: (s) => s.count, sortValue: (s) => s.count, text: (s) => intFmt(s.count) },
  { key: 'share', title: '占比', num: true, filterType: 'num', filterValue: (s) => share(s.count, persons.value), sortValue: (s) => s.count, text: (s) => `${share(s.count, persons.value)}%` },
]
const statusHf = useTableHeaderFilter(() => dashboard.value.statusDistribution, () => statusCols)
const statusFilteredTotal = computed(() => statusHf.filteredRows.value.reduce((n, s) => n + s.count, 0))

const workPage = shallowRef(1)
const workSize = shallowRef(20)
const workCols: OaCol<WorkTypeRow>[] = [
  { key: 'workTypeText', title: '用工性质', filterType: 'enum' },
  { key: 'count', title: '人数', num: true, filterType: 'num', filterValue: (w) => w.count, sortValue: (w) => w.count, text: (w) => intFmt(w.count) },
  { key: 'share', title: '占比', num: true, filterType: 'num', filterValue: (w) => share(w.count, workTypeTotal.value), sortValue: (w) => w.count, text: (w) => `${share(w.count, workTypeTotal.value)}%` },
]
const workHf = useTableHeaderFilter(() => dashboard.value.workTypeDistribution, () => workCols)
const workFilteredTotal = computed(() => workHf.filteredRows.value.reduce((n, w) => n + w.count, 0))

const trendPage = shallowRef(1)
const trendSize = shallowRef(20)
const trendCols: OaCol<TrendRow>[] = [
  { key: 'month', title: '月份', filterType: 'month' },
  { key: 'hireCount', title: '入职', num: true, filterType: 'num', filterValue: (p) => p.hireCount, sortValue: (p) => p.hireCount, text: (p) => intFmt(p.hireCount) },
  { key: 'leaveCount', title: '离职', num: true, filterType: 'num', filterValue: (p) => p.leaveCount, sortValue: (p) => p.leaveCount, text: (p) => intFmt(p.leaveCount) },
  { key: 'net', title: '净增', num: true, filterType: 'num', filterValue: net, sortValue: net }, // cell-net 槽: 净增带正负色
]
const trendHf = useTableHeaderFilter(() => trendPoints.value, () => trendCols)
const trendFilteredTotals = computed(() => trendTotals(trendHf.filteredRows.value))

type ReportTargetKey = 'dept' | 'status' | 'work' | 'trend'
const activeReport = shallowRef<ReportTargetKey>('dept')

useFilterRail(computed<FilterRailConfig>(() => ({
  targets: [
    {
      key: 'dept',
      label: '部门在职人数',
      shortLabel: '部门',
      cols: deptCols,
      colFilters: deptHf.colFilters.value,
      conflictCols: deptHf.conflictCols.value,
      facetLoader: deptHf.facetLoader,
      priorityCols: ['departmentName', 'count', 'share'],
      onUpdateColFilters: (next) => { deptHf.colFilters.value = next },
      onClearAll: deptHf.clearColFilters,
    },
    {
      key: 'status',
      label: '人员状态结构',
      shortLabel: '状态',
      cols: statusCols,
      colFilters: statusHf.colFilters.value,
      conflictCols: statusHf.conflictCols.value,
      facetLoader: statusHf.facetLoader,
      priorityCols: ['workStatusText', 'count', 'share'],
      onUpdateColFilters: (next) => { statusHf.colFilters.value = next },
      onClearAll: statusHf.clearColFilters,
    },
    {
      key: 'work',
      label: '用工性质结构',
      shortLabel: '用工',
      cols: workCols,
      colFilters: workHf.colFilters.value,
      conflictCols: workHf.conflictCols.value,
      facetLoader: workHf.facetLoader,
      priorityCols: ['workTypeText', 'count', 'share'],
      onUpdateColFilters: (next) => { workHf.colFilters.value = next },
      onClearAll: workHf.clearColFilters,
    },
    {
      key: 'trend',
      label: '入离月报',
      shortLabel: '入离',
      cols: trendCols,
      colFilters: trendHf.colFilters.value,
      conflictCols: trendHf.conflictCols.value,
      facetLoader: trendHf.facetLoader,
      priorityCols: ['month', 'hireCount', 'leaveCount', 'net'],
      onUpdateColFilters: (next) => { trendHf.colFilters.value = next },
      onClearAll: trendHf.clearColFilters,
    },
  ],
  activeTarget: activeReport.value,
  onSelectTarget: (key) => { activeReport.value = key as ReportTargetKey },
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
      <div class="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
        <span>生成日期 {{ generatedAt }}</span>
      </div>

      <div class="grid grid-cols-1 items-start gap-4 xl:grid-cols-2">
        <!-- 部门在职人数 -->
        <div class="flex flex-col gap-2">
          <div class="flex flex-wrap items-baseline gap-2">
            <span class="text-[15px] font-bold">部门在职人数报表</span>
            <span class="text-[12px] text-ink-3">合计 {{ intFmt(deptTotal) }} 人</span>
          </div>
          <ListPane
            v-model:col-filters="deptHf.colFilters.value"
            v-model:sort="deptHf.sort.value"
            v-model:page="deptPage"
            v-model:page-size="deptSize"
            header-filter
            :cols="deptCols"
            :rows="deptHf.filteredRows.value"
            :facet-loader="deptHf.facetLoader"
            :conflict-cols="deptHf.conflictCols.value"
            :filter-epoch="deptHf.filterEpoch.value"
            :row-key="deptIdOf"
            empty-text="暂无部门在职记录。"
          >
            <template #foot>
              <tr
                v-if="deptHf.filteredRows.value.length"
                class="border-t border-line font-semibold text-ink"
              >
                <td class="py-2 pr-3">
                  合计
                </td>
                <td class="num py-2 pr-3 text-right">
                  {{ intFmt(deptFilteredTotal) }}
                </td>
                <td class="num py-2 text-right">
                  {{ share(deptFilteredTotal, deptTotal) }}%
                </td>
              </tr>
            </template>
          </ListPane>
        </div>

        <!-- 人员状态结构 -->
        <div class="flex flex-col gap-2">
          <div class="flex flex-wrap items-baseline gap-2">
            <span class="text-[15px] font-bold">人员状态结构报表</span>
            <span class="text-[12px] text-ink-3">人员合计 {{ intFmt(persons) }} 人</span>
          </div>
          <ListPane
            v-model:col-filters="statusHf.colFilters.value"
            v-model:sort="statusHf.sort.value"
            v-model:page="statusPage"
            v-model:page-size="statusSize"
            header-filter
            :cols="statusCols"
            :rows="statusHf.filteredRows.value"
            :facet-loader="statusHf.facetLoader"
            :conflict-cols="statusHf.conflictCols.value"
            :filter-epoch="statusHf.filterEpoch.value"
            :row-key="(s: StatusRow) => s.workStatus"
          >
            <template #foot>
              <tr
                v-if="statusHf.filteredRows.value.length"
                class="border-t border-line font-semibold text-ink"
              >
                <td class="py-2 pr-3">
                  合计
                </td>
                <td class="num py-2 pr-3 text-right">
                  {{ intFmt(statusFilteredTotal) }}
                </td>
                <td class="num py-2 text-right">
                  {{ share(statusFilteredTotal, persons) }}%
                </td>
              </tr>
            </template>
          </ListPane>
        </div>

        <!-- 用工性质结构 -->
        <div class="flex flex-col gap-2">
          <div class="flex flex-wrap items-baseline gap-2">
            <span class="text-[15px] font-bold">在职用工性质结构报表</span>
            <span class="text-[12px] text-ink-3">合计 {{ intFmt(workTypeTotal) }} 人</span>
          </div>
          <ListPane
            v-model:col-filters="workHf.colFilters.value"
            v-model:sort="workHf.sort.value"
            v-model:page="workPage"
            v-model:page-size="workSize"
            header-filter
            :cols="workCols"
            :rows="workHf.filteredRows.value"
            :facet-loader="workHf.facetLoader"
            :conflict-cols="workHf.conflictCols.value"
            :filter-epoch="workHf.filterEpoch.value"
            :row-key="(w: WorkTypeRow) => w.workType"
            empty-text="暂无在职员工。"
          >
            <template #foot>
              <tr
                v-if="workHf.filteredRows.value.length"
                class="border-t border-line font-semibold text-ink"
              >
                <td class="py-2 pr-3">
                  合计
                </td>
                <td class="num py-2 pr-3 text-right">
                  {{ intFmt(workFilteredTotal) }}
                </td>
                <td class="num py-2 text-right">
                  {{ share(workFilteredTotal, workTypeTotal) }}%
                </td>
              </tr>
            </template>
          </ListPane>
        </div>

        <!-- 入离月报 -->
        <div class="flex flex-col gap-2">
          <div class="flex flex-wrap items-baseline gap-2">
            <span class="text-[15px] font-bold">近 12 个月入离月报</span>
            <span class="text-[12px] text-ink-3">
              入职 {{ intFmt(totals.hire) }} · 离职 {{ intFmt(totals.leave) }}
            </span>
          </div>
          <ListPane
            v-model:col-filters="trendHf.colFilters.value"
            v-model:sort="trendHf.sort.value"
            v-model:page="trendPage"
            v-model:page-size="trendSize"
            header-filter
            :cols="trendCols"
            :rows="trendHf.filteredRows.value"
            :facet-loader="trendHf.facetLoader"
            :conflict-cols="trendHf.conflictCols.value"
            :filter-epoch="trendHf.filterEpoch.value"
            :row-key="(p: TrendRow) => p.month"
            empty-text="暂无入离数据。"
          >
            <template #cell-net="{ row }">
              <span
                class="font-semibold"
                :class="net(row) >= 0 ? 'text-up' : 'text-down'"
              >{{ net(row) > 0 ? '+' : '' }}{{ intFmt(net(row)) }}</span>
            </template>
            <template #foot>
              <tr
                v-if="trendHf.filteredRows.value.length"
                class="border-t border-line font-semibold text-ink"
              >
                <td class="py-2 pr-3">
                  合计
                </td>
                <td class="num py-2 pr-3 text-right">
                  {{ intFmt(trendFilteredTotals.hire) }}
                </td>
                <td class="num py-2 pr-3 text-right">
                  {{ intFmt(trendFilteredTotals.leave) }}
                </td>
                <td
                  class="num py-2 text-right"
                  :class="trendFilteredTotals.hire - trendFilteredTotals.leave >= 0 ? 'text-up' : 'text-down'"
                >
                  {{ trendFilteredTotals.hire - trendFilteredTotals.leave > 0 ? '+' : '' }}{{ intFmt(trendFilteredTotals.hire - trendFilteredTotals.leave) }}
                </td>
              </tr>
            </template>
          </ListPane>
        </div>
      </div>
    </template>
  </div>
</template>