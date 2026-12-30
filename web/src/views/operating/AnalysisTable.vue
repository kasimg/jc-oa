<script setup lang="ts">
// 经营分析 · 视图明细表 (ticket 09): 本期/环比/同比列、列排序、行展开与金额下钻.
import { computed, ref } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import type { ColumnFilterMap, TableSortState } from '@/biz/tableFilter'
import OperatingAmount from '@/components/OperatingAmount.vue'
import { OPERATING_ANALYSIS_ROWS, OPERATING_HIDDEN, type OperatingAnalysisRow } from '@/data/operating'
import {
  abnormalText, amountNumber, analysisMetricValue, compareMetrics, metricLabel, operatingDelta,
  operatingMoney,
} from '@/biz/operating'

const props = defineProps<{
  tab: string
  metric: string
  compare: 'prev' | 'yoy' | ''
}>()

const emit = defineEmits<{
  drill: [row: OperatingAnalysisRow, field: string, label: string]
}>()
const colFilters = defineModel<ColumnFilterMap>('colFilters', { default: () => ({}) })
const sort = defineModel<TableSortState>('sort', { default: () => ({ key: '', dir: '' }) })

const page = ref(1)
const pageSize = ref(20)
const expandedKeys = ref<(string | number)[]>([])

function compareValueOf(row: OperatingAnalysisRow, which: 'current' | 'base'): string {
  if (which === 'current') return analysisMetricValue(row, props.metric)
  const m = compareMetrics(row, props.compare === 'yoy' ? 'yoy' : 'prev')
  if (!m) return ''
  const v = (m as unknown as Record<string, unknown>)[props.metric]
  return typeof v === 'string' ? v : ''
}

function compareNum(row: OperatingAnalysisRow, key: string): number | null {
  const cur = amountNumber(compareValueOf(row, 'current'))
  const base = amountNumber(compareValueOf(row, 'base'))
  if (key === 'compareCurrent') return cur
  if (key === 'compareBase') return base
  if (key === 'compareDiff') return cur === null || base === null ? null : cur - base
  if (key === 'compareRate') return cur === null || base === null || base === 0
    ? null : (cur - base) / Math.abs(base)
  return null
}

function amountCol(key: string, title: string): OaCol<OperatingAnalysisRow> {
  return {
    key, title, num: true, filterType: 'num',
    text: (r) => {
      const raw = (r as unknown as Record<string, unknown>)[key]
      return raw ? operatingMoney(String(raw)) : '—'
    },
    filterValue: (r) => analysisMetricValue(r, key) || null,
    sortValue: (r) => analysisMetricValue(r, key) || null,
  }
}

const cols = computed<OaCol<OperatingAnalysisRow>[]>(() => {
  const hidden = OPERATING_HIDDEN.analysis
  const out: OaCol<OperatingAnalysisRow>[] = [
    { key: 'expand', title: '', width: 'w-[52px]', filterable: false, sortable: false },
    { key: 'rank', title: '排名', width: 'w-[64px]', num: true, filterType: 'num', text: (r) => String(r.rank), filterValue: (r) => r.rank, sortValue: (r) => r.rank },
    { key: 'dimLabel', title: '维度', strong: true, filterType: 'enum', text: (r) => r.dimLabel || '—', filterValue: (r) => r.dimLabel || '' },
    { key: 'proj', title: '项目', filterType: 'enum', text: (r) => r.proj || '—', filterValue: (r) => r.proj || '' },
  ]
  if (!hidden.includes('customerShort')) {
    out.push({ key: 'customerShort', title: '客户简称', filterType: 'enum', text: (r) => r.customerShort || '—', filterValue: (r) => r.customerShort || '' })
  }
  out.push(
    { key: 'industry', title: '行业', filterType: 'enum', text: (r) => r.industry || '—', filterValue: (r) => r.industry || '' },
    { key: 'owner', title: '负责人', filterType: 'enum', text: (r) => r.owner || '—', filterValue: (r) => r.owner || '' },
    { key: 'month', title: '月份', filterType: 'month', text: (r) => r.month || '—', filterValue: (r) => r.month || '' },
  )
  if (props.tab === 'abnormal') {
    out.push({
      key: 'abnormalCategoryText', title: '异常类别', filterType: 'enum',
      text: (r) => r.abnormalCategoryText || abnormalText(r.abnormalCategory),
      filterValue: (r) => r.abnormalCategoryText || abnormalText(r.abnormalCategory),
    })
  }
  if (props.compare && !hidden.includes(props.metric)) {
    const baseLabel = props.compare === 'yoy' ? '同比' : '环比'
    out.push(
      { key: 'compareCurrent', title: `本期${metricLabel(props.metric)}`, num: true, filterType: 'num', text: () => '—', filterValue: (r) => compareValueOf(r, 'current') || null, sortValue: (r) => compareValueOf(r, 'current') || null },
      { key: 'compareBase', title: `${baseLabel}${metricLabel(props.metric)}`, num: true, filterType: 'num', text: () => '—', filterValue: (r) => compareValueOf(r, 'base') || null, sortValue: (r) => compareValueOf(r, 'base') || null },
      {
        key: 'compareDiff', title: '差额', num: true, filterType: 'num',
        text: (r) => operatingDelta(compareValueOf(r, 'current'), compareValueOf(r, 'base')).diff,
        filterValue: (r) => compareNum(r, 'compareDiff'),
        sortValue: (r) => compareNum(r, 'compareDiff'),
      },
      {
        key: 'compareRate', title: '增幅', num: true, filterType: 'num',
        text: (r) => operatingDelta(compareValueOf(r, 'current'), compareValueOf(r, 'base')).rate,
        filterValue: (r) => compareNum(r, 'compareRate'),
        sortValue: (r) => compareNum(r, 'compareRate'),
      },
    )
  }
  const defs: [string, string][] = [
    ['projectReceivable', '项目应收'], ['customerReceived', '客户回款'],
    ['supplierPayable', '供应商应付'], ['supplierPaid', '供应商实付(项目口径)'],
    ['supplierPaidCash', '供应商逐笔实付'], ['supplierActualUnpaid', '供应商实际未付余额'],
    ['projectUnsettled', '项目未付清结算金额'], ['projectBalance', '项目结余'],
    ['internalBaseCost', '内部基地成本'],
    ['expenseAmount', '费用成本'], ['expenseCashPaid', '费用现金支出'], ['overdueAmount', '逾期金额'],
  ]
  for (const [key, title] of defs) if (!hidden.includes(key)) out.push(amountCol(key, title))
  return out
})

const EXPAND_FIELDS: [string, string][] = [
  ['projectReceivable', '项目应收'], ['ourInvoiced', '我方开票'], ['customerReceived', '客户回款'],
  ['customerUnreceived', '客户未回款'], ['supplierPayable', '供应商应付'], ['pendingTotal', '待结算金额'],
  ['supplierPaid', '供应商实付(项目口径)'], ['otherPayable', '其他应付'], ['projectPayable', '项目应付'],
  ['internalBaseCost', '内部基地成本'],
  ['dualDiff', '双侧结算差额'], ['projectBalance', '项目结余'], ['projectUnsettled', '项目未付清结算金额'],
  ['expenseCashPaid', '费用现金支出'], ['reimCashPaid', '报销现金支出'],
]

function expandMetric(row: OperatingAnalysisRow, which: 'current' | 'prev' | 'yoy', key: string): string {
  const m = which === 'current' ? row.current : which === 'prev' ? row.previousPeriod : row.yearAgo
  if (!m) return '—'
  const v = (m as unknown as Record<string, unknown>)[key]
  return typeof v === 'string' ? operatingMoney(v) : '—'
}

const rowKey = (row: OperatingAnalysisRow): string =>
  `${row.dimKey}|${row.month}|${row.proj}|${row.abnormalCategory}`

function toggleExpand(key: string): void {
  expandedKeys.value = expandedKeys.value.includes(key)
    ? expandedKeys.value.filter((k) => k !== key) : [...expandedKeys.value, key]
}
</script>

<template>
  <OaTable
    v-model:page="page"
    v-model:page-size="pageSize"
    v-model:expanded-keys="expandedKeys"
    v-model:col-filters="colFilters"
    v-model:sort="sort"
    header-filter
    :cols="cols"
    :rows="OPERATING_ANALYSIS_ROWS"
    :row-key="rowKey"
    min-width="min-w-[1700px]"
    empty-text="当前筛选下无经营分析行"
  >
    <template #cell-expand="{ row }">
      <button
        type="button"
        class="btn xs ghost"
        :data-test="`analysis-expand-btn-${row.dimKey || 'unknown'}`"
        @click.stop="toggleExpand(rowKey(row))"
      >
        {{ expandedKeys.includes(rowKey(row)) ? '收起' : '展开' }}
      </button>
    </template>
    <template #cell-compareCurrent="{ row }">
      <OperatingAmount
        :value="compareValueOf(row, 'current')"
        field="compareCurrent"
        :hidden="[]"
        :label="`本期${metricLabel(metric)}`"
        @drill="emit('drill', row, metric, metricLabel(metric))"
      />
    </template>
    <template #cell-compareBase="{ row }">
      <OperatingAmount
        :value="compareValueOf(row, 'base')"
        field="compareBase"
        :hidden="[]"
        :label="`${compare === 'yoy' ? '同比' : '环比'}${metricLabel(metric)}`"
        @drill="emit('drill', row, metric, metricLabel(metric))"
      />
    </template>
    <template #cell-projectReceivable="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'projectReceivable')"
        field="projectReceivable"
        :hidden="OPERATING_HIDDEN.analysis"
        label="项目应收"
        @drill="emit('drill', row, 'projectReceivable', '项目应收')"
      />
    </template>
    <template #cell-customerReceived="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'customerReceived')"
        field="customerReceived"
        :hidden="OPERATING_HIDDEN.analysis"
        label="客户回款"
        @drill="emit('drill', row, 'customerReceived', '客户回款')"
      />
    </template>
    <template #cell-supplierPayable="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'supplierPayable')"
        field="supplierPayable"
        :hidden="OPERATING_HIDDEN.analysis"
        label="供应商应付"
        @drill="emit('drill', row, 'supplierPayable', '供应商应付')"
      />
    </template>
    <template #cell-supplierPaid="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'supplierPaid')"
        field="supplierPaid"
        :hidden="OPERATING_HIDDEN.analysis"
        label="供应商实付"
        @drill="emit('drill', row, 'supplierPaid', '供应商实付')"
      />
    </template>
    <template #cell-supplierPaidCash="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'supplierPaidCash')"
        field="supplierPaidCash"
        :hidden="OPERATING_HIDDEN.analysis"
        label="供应商逐笔实付"
        @drill="emit('drill', row, 'supplierPaidCash', '供应商逐笔实付')"
      />
    </template>
    <template #cell-supplierActualUnpaid="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'supplierActualUnpaid')"
        field="supplierActualUnpaid"
        :hidden="OPERATING_HIDDEN.analysis"
        label="供应商实际未付余额"
        @drill="emit('drill', row, 'supplierActualUnpaid', '供应商实际未付余额')"
      />
    </template>
    <template #cell-projectUnsettled="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'projectUnsettled')"
        field="projectUnsettled"
        :hidden="OPERATING_HIDDEN.analysis"
        label="项目未付清结算金额"
        @drill="emit('drill', row, 'projectUnsettled', '项目未付清结算金额')"
      />
    </template>
    <template #cell-projectBalance="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'projectBalance')"
        field="projectBalance"
        :hidden="OPERATING_HIDDEN.analysis"
        label="项目结余"
        @drill="emit('drill', row, 'projectBalance', '项目结余')"
      />
    </template>
    <template #cell-internalBaseCost="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'internalBaseCost')"
        field="internalBaseCost"
        :hidden="OPERATING_HIDDEN.analysis"
        label="内部基地成本"
        @drill="emit('drill', row, 'internalBaseCost', '内部基地成本')"
      />
    </template>
    <template #cell-expenseAmount="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'expenseAmount')"
        field="expenseAmount"
        :hidden="OPERATING_HIDDEN.analysis"
        label="费用成本"
        @drill="emit('drill', row, 'expenseAmount', '费用成本')"
      />
    </template>
    <template #cell-expenseCashPaid="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'expenseCashPaid')"
        field="expenseCashPaid"
        :hidden="OPERATING_HIDDEN.analysis"
        label="费用现金支出"
        @drill="emit('drill', row, 'expenseCashPaid', '费用现金支出')"
      />
    </template>
    <template #cell-overdueAmount="{ row }">
      <OperatingAmount
        :value="analysisMetricValue(row, 'overdueAmount')"
        field="overdueAmount"
        :hidden="OPERATING_HIDDEN.analysis"
        label="逾期金额"
        @drill="emit('drill', row, 'overdueAmount', '逾期金额')"
      />
    </template>
    <template #expand="{ row }">
      <div
        class="grid grid-cols-1 gap-3 px-1 pb-2.5 pt-1 text-[12.5px] md:grid-cols-2 xl:grid-cols-3"
        :data-test="`analysis-expand-${row.dimKey || 'unknown'}`"
      >
        <div>
          <div class="mb-1 font-bold text-ink-3">
            本期 / 环比 / 同比（{{ metricLabel(metric) }}）
          </div>
          <div
            v-for="[field, label] in EXPAND_FIELDS"
            :key="field"
            class="flex justify-between gap-2"
          >
            <template v-if="!OPERATING_HIDDEN.analysis.includes(field)">
              <span class="text-ink-3">{{ label }}</span>
              <span class="tabular-nums text-ink-2">
                {{ expandMetric(row, 'current', field) }} /
                {{ expandMetric(row, 'prev', field) }} /
                {{ expandMetric(row, 'yoy', field) }}
              </span>
            </template>
          </div>
        </div>
        <div>
          <div class="mb-1 font-bold text-ink-3">
            归属与证据
          </div>
          <div>维度：{{ row.dimLabel || '—' }}（{{ row.dimKey || '待核实' }}）</div>
          <div>项目：{{ row.proj || '—' }} · 月份：{{ row.month || '—' }}</div>
          <div>客户简称：{{ row.customerShort || '—' }} · 行业：{{ row.industry || '—' }} · 负责人：{{ row.owner || '—' }}</div>
          <div>指标区间：{{ row.from || '—' }} ~ {{ row.to || '—' }}</div>
          <div
            v-if="row.needsVerify"
            class="text-warn"
          >
            待核实：{{ row.pendingVerify.join('、') }}
          </div>
          <div v-if="row.abnormalCategoryText">
            异常类别：{{ row.abnormalCategoryText }}
          </div>
          <div>结算缺失：{{ row.current.settlementMissing ? '是' : '否' }} · 未结算提示保留在汇总</div>
        </div>
        <div>
          <div class="mb-1 font-bold text-ink-3">
            对比（{{ compare || '未选择' }}）
          </div>
          <div v-if="compare">
            <div>本期：{{ operatingMoney(compareValueOf(row, 'current')) }}</div>
            <div>对比期：{{ operatingMoney(compareValueOf(row, 'base')) }}</div>
            <div>差额：{{ operatingDelta(compareValueOf(row, 'current'), compareValueOf(row, 'base')).diff }}</div>
            <div>增幅：{{ operatingDelta(compareValueOf(row, 'current'), compareValueOf(row, 'base')).rate }}</div>
          </div>
          <div
            v-else
            class="text-ink-3"
          >
            选择页签上方「环比上期 / 同比去年同期」查看对比
          </div>
        </div>
      </div>
    </template>
  </OaTable>
</template>
