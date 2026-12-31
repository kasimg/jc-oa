<script setup lang="ts">
// 薪酬报表台账区 (自 PayrollReportPanel 拆出以消除看板签 KpiStrip + OaTable 混排):
// 三张固定报表台账 (月度工资汇总/年度个税/部门人力成本) + 表头筛选 + 受控 CSV 导出。
import { shallowRef } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  SAL_REPORT_DEPT, SAL_REPORT_MONTHLY, SAL_REPORT_TAX,
  exportDeptReport, exportMonthlyReport, exportTaxReport,
} from '@/data/payrollReport'
import { submitWithToast, toast } from '@/stores/toast'
import { csvTable, downloadCsv } from '@/utils/csv'
import { money } from '@/utils/format'

const props = defineProps<{ year: string }>()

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

const monthlyFilter = useTableHeaderFilter<MonthlyRow>(() => SAL_REPORT_MONTHLY, () => monthlyCols, { topFilterKey: () => props.year })
const taxFilter = useTableHeaderFilter<TaxRow>(() => SAL_REPORT_TAX, () => taxCols, { topFilterKey: () => props.year })
const deptFilter = useTableHeaderFilter<DeptRow>(() => SAL_REPORT_DEPT, () => deptCols, { topFilterKey: () => props.year })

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
    downloadCsv(`月度工资汇总_${props.year}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportMonthlyReport(Number(props.year), 0)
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
    downloadCsv(`年度个税_${props.year}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportTaxReport(Number(props.year))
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
    downloadCsv(`部门人力成本_${props.year}.csv`, csv)
    toast(`已导出 ${rows.length} 行`, 'ok')
    return
  }
  await submitWithToast(() => exportDeptReport(Number(props.year), 0)
    .then((n) => toast(`已导出 ${n} 行`, 'ok')), '导出部门人力成本')
}

defineExpose({ exportMonthly, exportTax, exportDept })
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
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
