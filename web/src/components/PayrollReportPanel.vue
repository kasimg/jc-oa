<script setup lang="ts">
// 报表分析面板 (刀10): 两图 (ChartCard+ColChart: 薪资趋势 12 月 + 调薪分析) +
// 三张固定报表台账 (PayrollReportTables) + 年度筛选收口至左侧 FilterRail。
// 数据源 = GET /api/payroll/report/stats|monthly-summary|tax-year|dept-cost 单年一拉全。
import { computed, onMounted, shallowRef } from 'vue'
import { RefreshCw } from 'lucide-vue-next'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import PayrollReportTables from '@/components/PayrollReportTables.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { SAL_REPORT_STATS, loadPayrollReports } from '@/data/payrollReport'
import { money, yearCandidates } from '@/utils/format'

const now = new Date()
const year = shallowRef(String(now.getFullYear()))
const busy = shallowRef(false)
const loadError = shallowRef('')
const tablesRef = shallowRef<{
  exportMonthly(): Promise<void>
  exportTax(): Promise<void>
  exportDept(): Promise<void>
} | null>(null)

const yearOpts = yearCandidates(String(now.getFullYear())).map((y) => ({ value: y, label: y }))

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

useFilterRail(computed<FilterRailConfig>(() => ({
  sharedLabel: '筛选条件',
  sharedFilters: [
    {
      key: 'year',
      label: '年度',
      kind: 'select',
      value: year.value,
      options: yearOpts,
      onUpdate: (v) => {
        year.value = v
        void reload()
      },
    },
  ],
})))

// ──── 概况卡与趋势图派生 ────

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
  await tablesRef.value?.exportMonthly()
}
async function exportTax(): Promise<void> {
  await tablesRef.value?.exportTax()
}
async function exportDept(): Promise<void> {
  await tablesRef.value?.exportDept()
}

/** 报表导出把手 (样式漏网清剿刀A): 三卡「导出 CSV」钮上提薪酬页 #tab-actions (报表签激活时渲染),
 *  年度筛选状态与导出转发留本面板 (照 PayrollSlipPanel defineExpose 先例) */
export interface PayrollReportHandle {
  exportMonthly(): Promise<void>
  exportTax(): Promise<void>
  exportDept(): Promise<void>
}
defineExpose<PayrollReportHandle>({ exportMonthly, exportTax, exportDept })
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

    <!-- ──── 三张固定报表台账 (已拆子组件避免看板签混表) ──── -->
    <PayrollReportTables
      ref="tablesRef"
      :year="year"
    />
  </div>
</template>
