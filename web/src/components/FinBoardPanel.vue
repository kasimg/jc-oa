<script setup lang="ts">
// 财务看板视图（只读）—— /finboard 独立页本体（F93，一套口径一个入口）
// 两套口径并列：权责发生（开票/验收归月）与现金流（实际收付）；成本与成本管理页同源（costledger），现金来自 banks
import { computed, ref, shallowRef } from 'vue'
import { AlertTriangle, Landmark, Receipt, TrendingUp, Wallet } from 'lucide-vue-next'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import HBarList from '@/components/HBarList.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { DONUT_CIRC, GRANS, costTopRows, costTotal, donutSegs, wan, type Gran } from '@/data/costledger'
import { decFixed, decShift, parseDec } from '@/biz/decimal'
import { money } from '@/utils/format'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { BANK_ACCOUNTS, bankCashTotal } from '@/data/banks'
import { FIN_BASES, boardDefaultPeriod, boardPivot, boardPeriodOptions, boardRevCost, boardStats, type Basis, type PivotRow } from '@/data/finboard'
import { toast } from '@/stores/toast'
import { csvRow, downloadCsv } from '@/utils/csv'

const boardGran = ref<Gran>(GRANS.month)
const boardPeriod = ref(boardDefaultPeriod(GRANS.month))
const basis = ref<Basis>(FIN_BASES.accrual)
/* 粒度/口径挂 OaSelect (2026-11-05 统一刀, 原生 select 的 OS 弹层盖触发框退役):
 * update 回来是 string, 两个窄型 ref 走 handler 收窄; 切粒度即落默认期 (原 onBoardGran 口径) */
function onBoardGran(v: string): void {
  boardGran.value = v as Gran
  boardPeriod.value = boardDefaultPeriod(boardGran.value)
}
function onBasis(v: string): void {
  basis.value = v as Basis
}
const granOptions = [
  { v: GRANS.month, t: '按月' },
  { v: GRANS.quarter, t: '按季' },
  { v: GRANS.year, t: '按年' },
]
const basisOptions = [
  { v: FIN_BASES.accrual, t: FIN_BASES.accrual },
  { v: FIN_BASES.cash, t: FIN_BASES.cash },
]
const boardOptions = computed(() =>
  boardPeriodOptions(boardGran.value).map((o) => ({ v: o.value, t: o.label })))
const kpis = computed(() => boardStats(boardGran.value, boardPeriod.value, basis.value))
const KPI_ICONS = [Receipt, Wallet, AlertTriangle, Landmark, TrendingUp]
const KPI_TONES = ['bg-accent-soft text-accent', 'bg-info-soft text-info', 'bg-warn-soft text-warn', 'bg-warn-soft text-warn', 'bg-accent-soft text-accent']
const pivot = computed(() => boardPivot(boardGran.value, boardPeriod.value))
const pivotTitle = computed(() => `已开票信息：${boardGran.value} × 客户`)
// 刀3批4 迁 OaTable: 动态期列 = pivot.cols map (批1 BaseDailiesPanel 动态列先例); 逾期红名走动态槽
// (条件类放槽内 span, 与 td 级条件类同视觉); 原无分页迁后带统一分页 (20 默认)
const pivotPage = shallowRef(1)
const pivotPageSize = shallowRef(20)
function pivotCellText(row: PivotRow, ci: number): string {
  const c = row.cells[ci]
  return c ? fmtNum(c.value) : ''
}
function pivotCellCls(row: PivotRow, ci: number): string {
  return row.cells[ci]?.overdue ? 'font-bold text-down' : ''
}
const pivotCols = computed<OaCol<PivotRow>[]>(() => [
  { key: 'name', title: '客户', filterType: 'enum', tdClass: 'font-bold' },
  ...pivot.value.cols.map((c, ci): OaCol<PivotRow> => ({
    key: c,
    title: c,
    num: true,
    filterType: 'num',
    text: (r) => pivotCellText(r, ci),
    filterValue: (r) => r.cells[ci]?.value ?? null,
    sortValue: (r) => r.cells[ci]?.value ?? null,
  })),
  { key: 'total', title: '合计', num: true, filterType: 'num', tdClass: 'font-bold', text: (r) => fmtNum(r.total), filterValue: (r) => r.total, sortValue: (r) => r.total },
  { key: 'status', title: '回款状态', num: true, filterType: 'enum', tdClass: 'text-[12px] text-ink-3' },
])
const pivotFilter = useTableHeaderFilter<PivotRow>(
  () => pivot.value.rows,
  () => pivotCols.value,
  { topFilterKey: () => [boardGran.value, boardPeriod.value] },
)
const revCost = computed(() => boardRevCost(boardGran.value))
const rcMax = computed(() => Math.max(1, ...revCost.value.rows.map((r) => r.income)))
function rcH(n: number): number {
  return n > 0 ? Math.max(2, (n / rcMax.value) * 85) : 2
}
function rcWan(n: number): string {
  const d = parseDec(n)
  return `${d ? decFixed(decShift(d, -4), 1) : '0.0'}万`
}
function fmtNum(n: number): string {
  return n.toLocaleString('en-US', { maximumFractionDigits: 2 })
}
const boardTotal = computed(() => costTotal(boardGran.value, boardPeriod.value))
const boardDonut = computed(() => donutSegs(costTopRows(boardGran.value, boardPeriod.value), boardTotal.value))
const cashRows = computed(() => BANK_ACCOUNTS.map((b) => ({ label: b.name, value: b.balance })))

function exportBoardCsv(): void {
  const lines = [csvRow(['客户', ...pivot.value.cols, '合计', '回款状态'])]
  for (const r of pivotFilter.filteredRows.value) {
    lines.push(csvRow([
      r.name,
      ...r.cells.map((c) => (c ? money(c.value) : '')),
      money(r.total),
      r.status,
    ]))
  }
  downloadCsv(`已开票信息_${boardPeriod.value}.csv`, lines.join('\n'))
  toast(`已导出 已开票信息_${boardPeriod.value}.csv`)
}
useFilterRail(computed<FilterRailConfig>(() => ({
  sharedLabel: '筛选条件',
  sharedFilters: [
    {
      key: 'gran',
      label: '粒度',
      kind: 'select',
      value: boardGran.value,
      options: granOptions.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: onBoardGran,
    },
    {
      key: 'period',
      label: '期间',
      kind: 'select',
      value: boardPeriod.value,
      options: boardOptions.value.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: (v) => { boardPeriod.value = v },
    },
    {
      key: 'basis',
      label: '口径',
      kind: 'select',
      value: basis.value,
      options: basisOptions.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: onBasis,
    },
  ],
})))

/** 导出按钮随页骨架归页头默认槽 (无签页 = 标题右动作; 刀6 ToolRow 退役), 本件保留导出动作本体供页壳调用 */
defineExpose({ exportBoardCsv })
</script>

<template>
  <div>
    <!-- 筛选已迁入左侧 FilterRail（工单 07） -->

    <!-- KPI g-5, 随口径换第 1/4/5 张卡 -->
    <div class="grid grid-cols-5 gap-3">
      <div
        v-for="(k, i) in kpis"
        :key="k.label"
        class="rounded-[10px] border border-line px-4 py-3.5"
      >
        <span
          class="grid h-8 w-8 place-items-center rounded-[10px]"
          :class="KPI_TONES[i]"
        ><component
          :is="KPI_ICONS[i]"
          class="h-4 w-4"
        /></span>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          {{ k.label }}
        </div>
        <div
          class="num mt-1 text-left text-[22px] font-bold leading-none tracking-[-.02em]"
          :class="k.value.startsWith('-') ? 'text-down' : ''"
        >
          {{ k.value }}
        </div>
        <div
          v-if="k.foot"
          class="mt-2 text-[12px] leading-[1.6] text-ink-3"
        >
          {{ k.foot }}
        </div>
      </div>
    </div>

    <!-- 左 2/3: 透视 + 营收成本图 | 右 1/3: 成本结构 + 现金信息 -->
    <div class="mt-4 grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] items-start gap-4">
      <div class="flex flex-col gap-4">
        <section class="card overflow-hidden px-0 py-0">
          <div class="px-[18px] pb-3 pt-4">
            <div class="text-[15px] font-bold">
              {{ pivotTitle }}
            </div>
          </div>
          <div
            v-if="!pivot.rows.length"
            class="px-[18px] py-10 text-center text-[13px] leading-[1.8] text-ink-3"
          >
            这几期还没有开票<br>销项发票录入后出现在这里
          </div>
          <!-- 透视表 (刀3批4 迁 OaTable): 动态期列 + 逾期红名动态槽 (条件类槽内 span 同视觉); 空数据外置分支照原 (批3 customer 先例, OaTable 空态不触发) -->
          <OaTable
            v-else
            v-model:page="pivotPage"
            v-model:page-size="pivotPageSize"
            v-model:col-filters="pivotFilter.colFilters.value"
            v-model:sort="pivotFilter.sort.value"
            header-filter
            :cols="pivotCols"
            :rows="pivotFilter.filteredRows.value"
            :facet-loader="pivotFilter.facetLoader"
            :conflict-cols="pivotFilter.conflictCols.value"
            :filter-epoch="pivotFilter.filterEpoch.value"
            :row-key="(r: PivotRow) => r.name"
            empty-text="这几期还没有开票"
          >
            <template
              v-for="(c, ci) in pivot.cols"
              :key="c"
              #[`cell-${c}`]="{ row }"
            >
              <span :class="pivotCellCls(row, ci)">{{ pivotCellText(row, ci) }}</span>
            </template>
          </OaTable>
        </section>

        <section class="card px-[18px] py-4">
          <div class="text-[15px] font-bold">
            {{ revCost.title }}
          </div>
          <div class="relative mt-3 h-[150px]">
            <div class="absolute inset-0 flex flex-col justify-between">
              <span class="border-t border-line" />
              <span class="border-t border-line" />
              <span class="border-t border-line" />
              <span class="border-t border-line" />
            </div>
            <div class="relative flex h-full items-end gap-1">
              <div
                v-for="r in revCost.rows"
                :key="r.label"
                class="flex h-full min-w-0 flex-1 flex-col items-center"
                :title="`${r.label}：营收 ${rcWan(r.income)} / 成本 ${rcWan(r.cost)}`"
              >
                <span class="shrink-0 text-center text-[10.5px] leading-[12px] text-ink-3">营收 {{ rcWan(r.income) }}<br>成本 {{ rcWan(r.cost) }}</span>
                <span class="flex-1" />
                <span
                  class="w-[62%] rounded-t-[3px] bg-accent"
                  :style="{ height: `${rcH(r.income)}%` }"
                />
              </div>
            </div>
          </div>
          <div class="mt-1 flex gap-1">
            <span
              v-for="r in revCost.rows"
              :key="r.label"
              class="min-w-0 flex-1 truncate text-center text-[10.5px] text-ink-3"
            >{{ r.label }}</span>
          </div>
        </section>
      </div>

      <div class="flex flex-col gap-4">
        <section class="card px-[18px] py-4">
          <div class="text-[15px] font-bold">
            成本结构（{{ boardPeriod }}）
          </div>
          <div class="mt-3 flex items-center gap-5">
            <div class="relative shrink-0">
              <svg
                width="132"
                height="132"
                viewBox="0 0 132 132"
              >
                <circle
                  cx="66"
                  cy="66"
                  r="52"
                  fill="none"
                  stroke="var(--color-panel-2)"
                  stroke-width="15"
                />
                <circle
                  v-for="seg in boardDonut"
                  :key="seg.code"
                  cx="66"
                  cy="66"
                  r="52"
                  fill="none"
                  :stroke="seg.color"
                  stroke-width="15"
                  :stroke-dasharray="`${seg.len} ${DONUT_CIRC - seg.len}`"
                  :stroke-dashoffset="seg.offset"
                />
              </svg>
              <div class="absolute inset-0 grid place-items-center text-center leading-tight">
                <div>
                  <div class="text-[15px] font-bold">
                    {{ wan(boardTotal) }}
                  </div>
                  <div class="mt-0.5 text-[11px] text-ink-3">
                    {{ boardPeriod }}
                  </div>
                </div>
              </div>
            </div>
            <div class="min-w-0 flex-1">
              <div
                v-for="seg in boardDonut"
                :key="seg.code"
                class="flex items-center gap-2 py-[3px] text-[12.5px]"
              >
                <i
                  class="h-[9px] w-[9px] shrink-0 rounded-full"
                  :style="{ background: seg.color }"
                />
                <span class="min-w-0 flex-1 text-ink-2">{{ seg.name }}</span>
                <span class="num shrink-0 font-bold">{{ money(seg.amount).replace(/\.00$/, '') }}</span>
              </div>
            </div>
          </div>
        </section>

        <section class="card px-[18px] py-4">
          <div class="text-[15px] font-bold">
            现金信息
          </div>
          <div class="mt-3">
            <HBarList
              :rows="cashRows"
              :fmt="(n) => wan(n, false)"
            />
          </div>
          <div class="mt-3 flex items-center justify-between border-t border-line pt-2.5 text-[12.5px]">
            <span class="text-ink-3">现金合计</span>
            <span class="num font-bold">{{ money(bankCashTotal()) }}</span>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>
