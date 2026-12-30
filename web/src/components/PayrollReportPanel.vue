<script setup lang="ts">
// 报表分析面板 (刀10): 两图 (ChartCard+ColChart: 薪资趋势 12 月 + 调薪分析) +
// 三张固定报表台账 (月度工资汇总/年度个税/部门人力成本) + 受控 CSV 导出。
// 数据源 = GET /api/payroll/report/stats|monthly-summary|tax-year|dept-cost 单年一拉全。
import { computed, onMounted, shallowRef } from 'vue'
import { RefreshCw } from 'lucide-vue-next'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PaneRow from '@/components/PaneRow.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  SAL_REPORT_DEPT, SAL_REPORT_MONTHLY, SAL_REPORT_STATS, SAL_REPORT_TAX,
  exportDeptReport, exportMonthlyReport, exportTaxReport, loadPayrollReports,
} from '@/data/payrollReport'
import { submitWithToast, toast } from '@/stores/toast'
import { csvTable, downloadCsv } from '@/utils/csv'
import { money, yearCandidates } from '@/utils/format'

const now = new Date()
const year = shallowRef(String(now.getFullYear()))
const busy = shallowRef(false)
const loadError = shallowRef('')

// 年度筛选换装 OaSelect: 候选 = utils yearCandidates 单源近 15 年; 换年即重拉 (@change 同义搬到 update:model-value)
const yearOpts = yearCandidates(String(now.getFullYear())).map((y) => ({ v: y, t: y }))

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  try {
    await loadPayrollReports(Number(year.value))
    loadError.value = ''
  } catch (e) {
    loadError.value = e instanceof Error && e.message ? e.message : '读取薪酬报表失败，请重试'
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  void reload()
})

// ──── 三图派生 (概况卡 + 柱高归一) ────

const yearGross = computed(() => SAL_REPORT_STATS.reduce((s, r) => s + r.grossTotal, 0))
const yearNet = computed(() => SAL_REPORT_STATS.reduce((s, r) => s + r.netTotal, 0))
const yearAdjust = computed(() => SAL_REPORT_STATS.reduce((s, r) => s + r.adjustCount, 0))
const paidMonths = computed(() => SAL_REPORT_STATS.filter((r) => r.headcount > 0).length)

const statItems = computed<KpiStripItem[]>(() => [
  { label: '年度应发合计', value: money(yearGross.value), unit: '元' },
  { label: '年度实发合计', value: money(yearNet.value), unit: '元' },
  { label: '已计薪月份', value: paidMonths.value, unit: '/ 12 月' },
  { label: '全年调薪人次', value: yearAdjust.value, unit: '次' },
])

// 图表族单卡一图: 应发/调薪两份月度序列各一张 ColChart (旧手拼柱 1:1 迁)
const grossRows = computed(() => SAL_REPORT_STATS.map((r) => ({ label: `${r.statMonth}月`, value: r.grossTotal })))
const adjustRows = computed(() => SAL_REPORT_STATS.map((r) => ({ label: `${r.statMonth}月`, value: r.adjustCount })))

async function exportMonthly(): Promise<void> {
  if (monthlyFilter.hasActiveColFilters.value || monthlyFilter.sort.value.dir) {
    const rows = monthlyFilter.filteredRows.value
    const csv = csvTable([
      { head: '薪资组', cell: (r) => r.groupName },
      { head: '人数', cell: (r) => r.headcount },
      { head: '应发合计（元）', cell: (r) => r.grossTotal },
      { head: '个税合计（元）', cell: (r) => r.taxTotal },
      { head: '实发合计（元）', cell: (r) => r.netTotal },
    ], rows)
    downloadCsv(`月度工资汇总_${year.value}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportMonthlyReport(Number(year.value), 0)
    .then((n) => toast(`已导出 ${n} 行`, 'ok')), '导出月度工资汇总')
}
async function exportTax(): Promise<void> {
  if (taxFilter.hasActiveColFilters.value || taxFilter.sort.value.dir) {
    const rows = taxFilter.filteredRows.value
    const csv = csvTable([
      { head: '员工', cell: (r) => r.employeeName },
      { head: '计薪月数', cell: (r) => r.monthCount },
      { head: '应发合计（元）', cell: (r) => r.grossTotal },
      { head: '个税合计（元）', cell: (r) => r.taxTotal },
      { head: '实发合计（元）', cell: (r) => r.netTotal },
    ], rows)
    downloadCsv(`年度个税_${year.value}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportTaxReport(Number(year.value))
    .then((n) => toast(`已导出 ${n} 行`, 'ok')), '导出年度个税')
}
async function exportDept(): Promise<void> {
  if (deptFilter.hasActiveColFilters.value || deptFilter.sort.value.dir) {
    const rows = deptFilter.filteredRows.value
    const csv = csvTable([
      { head: '部门', cell: (r) => r.departmentName },
      { head: '人数', cell: (r) => r.headcount },
      { head: '应发合计（元）', cell: (r) => r.grossTotal },
      { head: '社保单位成本（元）', cell: (r) => r.socialCompanyTotal },
    ], rows)
    downloadCsv(`部门人力成本_${year.value}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportDeptReport(Number(year.value), 0)
    .then((n) => toast(`已导出 ${n} 行`, 'ok')), '导出部门人力成本')
}

/** 报表导出把手 (样式漏网清剿刀A): 三卡「导出 CSV」钮上提薪酬页 #tab-actions (报表签激活时渲染),
 *  年度筛选状态与导出逻辑留本面板 (照 PayrollSlipPanel defineExpose 先例) */
export interface PayrollReportHandle {
  exportMonthly(): Promise<void>
  exportTax(): Promise<void>
  exportDept(): Promise<void>
}
defineExpose<PayrollReportHandle>({ exportMonthly, exportTax, exportDept })

// ──── 三张固定报表台账 (OaTable 统一壳, 列表控件统一刀2批3): 原无分页, 迁后统一带 [10,20,50]
// 前端切片分页 (列表统一分页属视觉标准, 刀1 口径); 全只读无 actions 列 ────

const monthlyPage = shallowRef(1)
const monthlySize = shallowRef(20)
const taxPage = shallowRef(1)
const taxSize = shallowRef(20)
const deptPage = shallowRef(1)
const deptSize = shallowRef(20)

type MonthlyRow = (typeof SAL_REPORT_MONTHLY)[number]
type TaxRow = (typeof SAL_REPORT_TAX)[number]
type DeptRow = (typeof SAL_REPORT_DEPT)[number]

function reportIdOf(r: { id: string }): string {
  return r.id
}

const monthlyCols: OaCol<MonthlyRow>[] = [
  { key: 'groupName', title: '薪资组', strong: true, filterType: 'text' },
  { key: 'headcount', title: '人数', num: true, filterType: 'num' },
  { key: 'grossTotal', title: '应发合计（元）', num: true, filterType: 'num', text: (r) => money(r.grossTotal) },
  { key: 'taxTotal', title: '个税合计（元）', num: true, filterType: 'num', text: (r) => money(r.taxTotal) },
  { key: 'netTotal', title: '实发合计（元）', num: true, filterType: 'num', text: (r) => money(r.netTotal) },
]

const taxCols: OaCol<TaxRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'monthCount', title: '月数', num: true, filterType: 'num' },
  { key: 'grossTotal', title: '应发（元）', num: true, filterType: 'num', text: (r) => money(r.grossTotal) },
  { key: 'taxTotal', title: '个税（元）', num: true, filterType: 'num', text: (r) => money(r.taxTotal) },
]

const deptCols: OaCol<DeptRow>[] = [
  { key: 'departmentName', title: '部门', strong: true, filterType: 'text' },
  { key: 'headcount', title: '人数', num: true, filterType: 'num' },
  { key: 'grossTotal', title: '应发合计（元）', num: true, filterType: 'num', text: (r) => money(r.grossTotal) },
  { key: 'socialCompanyTotal', title: '社保单位成本（元）', num: true, filterType: 'num', text: (r) => money(r.socialCompanyTotal) },
]

const monthlyFilter = useTableHeaderFilter<MonthlyRow>(() => SAL_REPORT_MONTHLY, () => monthlyCols, { topFilterKey: () => year.value })
const taxFilter = useTableHeaderFilter<TaxRow>(() => SAL_REPORT_TAX, () => taxCols, { topFilterKey: () => year.value })
const deptFilter = useTableHeaderFilter<DeptRow>(() => SAL_REPORT_DEPT, () => deptCols, { topFilterKey: () => year.value })
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
      <button
        class="btn ghost ml-2 h-7 px-2 text-[12px]"
        @click="reload"
      >
        <RefreshCw class="h-3.5 w-3.5" /> 重试
      </button>
    </div>

    <div class="flex flex-wrap items-center gap-2">
      <OaSelect
        v-model="year"
        class="iw-s"
        :options="yearOpts"
        @update:model-value="reload"
      />
    </div>

    <!-- ──── 薪资概况 KpiStrip ──── -->
    <KpiStrip :items="statItems" />

    <!-- ──── 逐月趋势 (手拼柱卡 → ChartCard+ColChart 单卡一图; 主 应发 / 次 调薪人次) ──── -->
    <PaneRow template="split">
      <ChartCard title="薪资趋势（月度应发）">
        <ColChart
          :rows="grossRows"
          empty="该年还没有计薪数据"
        />
      </ChartCard>
      <ChartCard title="调薪分析（月度调薪人次）">
        <ColChart
          :rows="adjustRows"
          empty="该年还没有计薪数据"
        />
      </ChartCard>
    </PaneRow>

    <!-- ──── 月度工资汇总 ──── -->
    <section class="card flex min-h-0 flex-col overflow-hidden px-0 py-0">
      <div class="px-4 pt-4">
        <h3 class="text-[13.5px] font-semibold text-ink">
          月度工资汇总（{{ year }} 全年）
        </h3>
      </div>
      <OaTable
        v-model:page="monthlyPage"
        v-model:page-size="monthlySize"
        v-model:col-filters="monthlyFilter.colFilters.value"
        v-model:sort="monthlyFilter.sort.value"
        header-filter
        class="mt-3"
        :cols="monthlyCols"
        :rows="monthlyFilter.filteredRows.value"
        :facet-loader="monthlyFilter.facetLoader"
        :conflict-cols="monthlyFilter.conflictCols.value"
        :filter-epoch="monthlyFilter.filterEpoch.value"
        :row-key="reportIdOf"
        empty-text="该年还没有已生成的月度计薪单"
      />
    </section>

    <div class="grid grid-cols-1 gap-4 lg:grid-cols-2">
      <!-- ──── 年度个税 ──── -->
      <section class="card flex min-h-0 flex-col overflow-hidden px-0 py-0">
        <div class="px-4 pt-4">
          <h3 class="text-[13.5px] font-semibold text-ink">
            年度个税（按员工累计）
          </h3>
        </div>
        <OaTable
          v-model:page="taxPage"
          v-model:page-size="taxSize"
          v-model:col-filters="taxFilter.colFilters.value"
          v-model:sort="taxFilter.sort.value"
          header-filter
          class="mt-3"
          :cols="taxCols"
          :rows="taxFilter.filteredRows.value"
          :facet-loader="taxFilter.facetLoader"
          :conflict-cols="taxFilter.conflictCols.value"
          :filter-epoch="taxFilter.filterEpoch.value"
          :row-key="reportIdOf"
          empty-text="该年还没有计薪数据"
        />
      </section>

      <!-- ──── 部门人力成本 ──── -->
      <section class="card flex min-h-0 flex-col overflow-hidden px-0 py-0">
        <div class="px-4 pt-4">
          <h3 class="text-[13.5px] font-semibold text-ink">
            部门人力成本（{{ year }} 全年）
          </h3>
        </div>
        <OaTable
          v-model:page="deptPage"
          v-model:page-size="deptSize"
          v-model:col-filters="deptFilter.colFilters.value"
          v-model:sort="deptFilter.sort.value"
          header-filter
          class="mt-3"
          :cols="deptCols"
          :rows="deptFilter.filteredRows.value"
          :facet-loader="deptFilter.facetLoader"
          :conflict-cols="deptFilter.conflictCols.value"
          :filter-epoch="deptFilter.filterEpoch.value"
          :row-key="reportIdOf"
          empty-text="该年还没有计薪数据"
        />
      </section>
    </div>
  </div>
</template>
