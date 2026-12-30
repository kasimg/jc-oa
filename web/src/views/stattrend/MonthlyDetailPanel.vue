<script setup lang="ts">
// 入离趋势「逐月明细」表格 (样式漏网清剿刀A): 从 stattrend/index.vue 抽出, 看板只留
// KpiStrip + 图表卡, 表格归本子件 (page.kanban-tab「KpiStrip 与表格壳同文件共现」拆分)。
// 合计按 12 月窗口全量算 (不随翻页变) 走 foot 插槽; 净增带正负色走 cell 槽。
import { computed, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { PERSONNEL_STATISTICS } from '@/data/personnelStatistics'
import { intFmt } from '@/utils/format'

type TrendPoint = (typeof PERSONNEL_STATISTICS.dashboard.hireLeaveTrend)[number]

const props = defineProps<{ points: TrendPoint[], totals: { hire: number, leave: number } }>()

function monthOf(p: TrendPoint): string {
  return p.month
}

function net(p: { hireCount: number, leaveCount: number }): number {
  return p.hireCount - p.leaveCount
}

const detailCols: OaCol<TrendPoint>[] = [
  { key: 'month', title: '月份', filterType: 'month' },
  { key: 'hireCount', title: '入职', num: true, filterType: 'num', filterValue: (p) => p.hireCount, sortValue: (p) => p.hireCount, text: (p) => intFmt(p.hireCount) },
  { key: 'leaveCount', title: '离职', num: true, filterType: 'num', filterValue: (p) => p.leaveCount, sortValue: (p) => p.leaveCount, text: (p) => intFmt(p.leaveCount) },
  { key: 'net', title: '净增', num: true, filterType: 'num', filterValue: net, sortValue: net }, // cell-net 槽: 净增带正负色
]
const page = shallowRef(1)
const pageSize = shallowRef(20)

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => props.points, () => detailCols)

const filteredTotals = computed(() => ({
  hire: filteredRows.value.reduce((s, p) => s + p.hireCount, 0),
  leave: filteredRows.value.reduce((s, p) => s + p.leaveCount, 0),
}))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-2">
    <h2 class="text-[15px] font-bold text-ink">
      逐月明细
    </h2>
    <ListPane
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :cols="detailCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="monthOf"
    >
      <template #cell-net="{ row }">
        <span
          class="font-semibold"
          :class="net(row) >= 0 ? 'text-up' : 'text-down'"
        >{{ net(row) > 0 ? '+' : '' }}{{ intFmt(net(row)) }}</span>
      </template>
      <template #foot>
        <tr class="border-t border-line text-ink">
          <td class="py-2.5 pr-3 font-semibold">
            合计
          </td>
          <td class="num py-2.5 pr-3 text-right font-semibold">
            {{ intFmt(filteredTotals.hire) }}
          </td>
          <td class="num py-2.5 pr-3 text-right font-semibold">
            {{ intFmt(filteredTotals.leave) }}
          </td>
          <td
            class="num py-2.5 text-right font-semibold"
            :class="filteredTotals.hire - filteredTotals.leave >= 0 ? 'text-up' : 'text-down'"
          >
            {{ filteredTotals.hire - filteredTotals.leave > 0 ? '+' : '' }}{{ intFmt(filteredTotals.hire - filteredTotals.leave) }}
          </td>
        </tr>
      </template>
    </ListPane>
  </div>
</template>