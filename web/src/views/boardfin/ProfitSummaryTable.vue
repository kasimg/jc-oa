<script setup lang="ts">
// 收支看板「利润总量 · 按项目汇总」表格卡 (样式漏网清剿刀A): 从 boardfin/index.vue 抽出,
// 看板只留 KpiStrip + ChartCard, 表格归本子件 (page.kanban-tab「KpiStrip 与表格壳同文件共现」拆分)。
// 整行点击 emit pick 回父页跳项目详情 (名称不做链接, rowclick-policy 同口径); tbody 合计行迁 foot 插槽。
import { computed, shallowRef } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import type { FinProfitRow } from '@/biz/chart'
import { centsSum } from '@/biz/money'
import { money as money2 } from '@/utils/format'

const props = defineProps<{ rows: FinProfitRow[] }>()
const emit = defineEmits<{ pick: [id: string] }>()

/** 汇总表单元格：空值与 0 值显示「—」（原站口径），金额两位小数 */
function cell(n: number | null | undefined): string {
  return n === null || n === undefined || n === 0 ? '—' : money2(n)
}

const diffCell = (n: number | null | undefined): string => (n === null || n === undefined ? '—' : cell(n))
const profitCols: OaCol<FinProfitRow>[] = [
  { key: 'name', title: '项目', filterType: 'text' },
  { key: 'income', title: '项目应收', num: true, filterType: 'num', text: (r) => (r.receivable === null ? (r.customerEntered === false ? '未结算' : '—') : cell(r.income)), filterValue: (r) => (r.receivable === null ? null : r.income ?? 0), sortValue: (r) => (r.receivable === null ? null : r.income ?? 0) },
  { key: 'supplierPayable', title: '供应商应付', num: true, filterType: 'num', text: (r) => cell(r.supplierPayable ?? 0), filterValue: (r) => r.supplierPayable ?? 0, sortValue: (r) => r.supplierPayable ?? 0 },
  { key: 'pendingTotal', title: '待结算金额', num: true, filterType: 'num', text: (r) => cell(r.pendingTotal ?? 0), filterValue: (r) => r.pendingTotal ?? 0, sortValue: (r) => r.pendingTotal ?? 0 },
  { key: 'otherPayable', title: '其他应付', num: true, filterType: 'num', text: (r) => cell(r.otherPayable ?? 0), filterValue: (r) => r.otherPayable ?? 0, sortValue: (r) => r.otherPayable ?? 0 },
  { key: 'payable', title: '项目应付', num: true, filterType: 'num', text: (r) => cell(r.payable ?? 0), filterValue: (r) => r.payable ?? 0, sortValue: (r) => r.payable ?? 0 },
  { key: 'internalBaseCost', title: '内部基地成本', num: true, filterType: 'num', text: (r) => cell(r.internalBaseCost ?? 0), filterValue: (r) => r.internalBaseCost ?? 0, sortValue: (r) => r.internalBaseCost ?? 0 },
  { key: 'dualDiff', title: '双侧结算差额', num: true, filterType: 'num', text: (r) => diffCell(r.dualDiff), filterValue: (r) => r.dualDiff ?? null, sortValue: (r) => r.dualDiff ?? null },
  { key: 'profit', title: '项目结余', num: true, filterType: 'num', filterValue: (r) => r.profit ?? null, sortValue: (r) => r.profit ?? null }, // cell-profit 槽: 负数红名
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => props.rows, () => profitCols)

const profitSum = computed(() => {
  const rows = filteredRows.value
  const unknownIncome = rows.some((r) => r.receivable === null)
  return {
    income: unknownIncome ? null : centsSum(rows.map((r) => r.income ?? 0)),
    payable: centsSum(rows.map((r) => r.payable ?? 0)),
    internalBaseCost: centsSum(rows.map((r) => r.internalBaseCost ?? 0)),
    profit: unknownIncome ? null : centsSum(rows.map((r) => r.profit ?? 0)),
  }
})
const profitPage = shallowRef(1)
const profitPageSize = shallowRef(20)
</script>

<template>
  <div class="card flex min-h-0 min-w-0 flex-col">
    <div class="border-b border-line px-list-pad py-2.5 text-[13px] font-bold">
      项目应收应付 · 按项目汇总
    </div>
    <OaTable
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="profitPage"
      v-model:page-size="profitPageSize"
      header-filter
      :cols="profitCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: FinProfitRow) => r.id"
      :row-click="(r: FinProfitRow) => emit('pick', r.id)"
      empty-text="当前区间还没有项目"
    >
      <template #cell-name="{ row }">
        <!-- 名称不做链接: 整行点击进项目详情 -->
        <span class="font-semibold text-ink">{{ row.name }}</span>
      </template>
      <template #cell-profit="{ row }">
        <span
          class="num"
          :class="(row.profit ?? 0) < 0 ? 'text-down' : ''"
        >{{ cell(row.profit) }}</span>
      </template>
      <template #foot>
        <tr
          v-if="filteredRows.length"
          class="font-semibold"
        >
          <td>合计</td>
          <td class="num">
            {{ cell(profitSum.income) }}
          </td>
          <td />
          <td />
          <td />
          <td class="num">
            {{ cell(profitSum.payable) }}
          </td>
          <td class="num">
            {{ cell(profitSum.internalBaseCost) }}
          </td>
          <td />
          <td
            class="num"
            :class="(profitSum.profit ?? 0) < 0 ? 'text-down' : ''"
          >
            {{ cell(profitSum.profit) }}
          </td>
        </tr>
      </template>
    </OaTable>
  </div>
</template>