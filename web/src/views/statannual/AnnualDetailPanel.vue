<script setup lang="ts">
// 年度分析「逐月明细」表格 (样式漏网清剿刀A): 从 statannual/index.vue 抽出, 看板只留
// KpiStrip + 年份维度控件, 表格归本子件 (page.kanban-tab「KpiStrip 与表格壳同文件共现」拆分)。
// 窗口外行 opacity-50 走 rowClass; 年度合计按覆盖月全量算 (不随翻页变) 走 foot 插槽。
import { computed, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import type { YearPoint } from '@/data/personnelStatistics'
import { intFmt } from '@/utils/format'

const props = defineProps<{ year: number, rows: YearPoint[], totals: { hire: number, leave: number } }>()

function monthOf(r: YearPoint): string {
  return r.month
}

function net(p: { hireCount: number, leaveCount: number }): number {
  return p.hireCount - p.leaveCount
}

const annualCols: OaCol<YearPoint>[] = [
  { key: 'month', title: '月份', filterType: 'month', filterValue: (r) => r.month }, // cell-month 槽: 窗口外尾缀
  { key: 'hire', title: '入职', num: true, filterType: 'num', filterValue: (r) => (r.inWindow ? r.hireCount : null), sortValue: (r) => (r.inWindow ? r.hireCount : null) }, // 窗口外三格落「—」走 cell 槽
  { key: 'leave', title: '离职', num: true, filterType: 'num', filterValue: (r) => (r.inWindow ? r.leaveCount : null), sortValue: (r) => (r.inWindow ? r.leaveCount : null) },
  { key: 'net', title: '净增', num: true, filterType: 'num', filterValue: (r) => (r.inWindow ? net(r) : null), sortValue: (r) => (r.inWindow ? net(r) : null) }, // cell-net 槽: 净增带正负色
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
} = useTableHeaderFilter(() => props.rows, () => annualCols, {
  topFilterKey: () => props.year,
})

const filteredTotals = computed(() => {
  const inWin = filteredRows.value.filter((r) => r.inWindow)
  return {
    hire: inWin.reduce((s, r) => s + r.hireCount, 0),
    leave: inWin.reduce((s, r) => s + r.leaveCount, 0),
  }
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-2">
    <h2 class="text-[15px] font-bold text-ink">
      {{ year }} 年逐月明细
    </h2>
    <ListPane
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :cols="annualCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="monthOf"
      :row-class="(r: YearPoint) => (r.inWindow ? '' : 'opacity-50')"
    >
      <template #cell-month="{ row }">
        {{ row.month }}
        <span
          v-if="!row.inWindow"
          class="ml-1 text-[11px] text-ink-3"
        >窗口外</span>
      </template>
      <template #cell-hire="{ row }">
        <span
          v-if="row.inWindow"
        >{{ intFmt(row.hireCount) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-leave="{ row }">
        <span
          v-if="row.inWindow"
        >{{ intFmt(row.leaveCount) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-net="{ row }">
        <span
          v-if="row.inWindow"
          class="font-semibold"
          :class="net(row) >= 0 ? 'text-up' : 'text-down'"
        >{{ net(row) > 0 ? '+' : '' }}{{ intFmt(net(row)) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #foot>
        <tr class="border-t border-line text-ink">
          <td class="py-2.5 pr-3 font-semibold">
            年度合计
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