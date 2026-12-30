<script setup lang="ts">
// 经营总览 · 项目明细表 (ticket 09): 列排序/行展开/金额下钻; 字段隐列读服务端 hiddenColumns.
import { computed, ref } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import type { ColumnFilterMap, TableSortState } from '@/biz/tableFilter'
import OperatingAmount from '@/components/OperatingAmount.vue'
import { OPERATING_HIDDEN, OPERATING_ROWS, type OperatingProjectRow } from '@/data/operating'
import { abnormalText, operatingMoney, overviewMetricValue } from '@/biz/operating'

const emit = defineEmits<{ drill: [row: OperatingProjectRow, field: string, label: string] }>()
const colFilters = defineModel<ColumnFilterMap>('colFilters', { default: () => ({}) })
const sort = defineModel<TableSortState>('sort', { default: () => ({ key: '', dir: '' }) })

const page = ref(1)
const pageSize = ref(20)
const expandedKeys = ref<(string | number)[]>([])

function amountCol(key: string, title: string): OaCol<OperatingProjectRow> {
  return {
    key, title, num: true, filterType: 'num',
    text: (r) => {
      const raw = (r as unknown as Record<string, unknown>)[key]
      return raw ? operatingMoney(String(raw)) : '—'
    },
    filterValue: (r) => overviewMetricValue(r, key) || null,
    sortValue: (r) => overviewMetricValue(r, key) || null,
  }
}

const cols = computed<OaCol<OperatingProjectRow>[]>(() => {
  const hidden = OPERATING_HIDDEN.overview
  const out: OaCol<OperatingProjectRow>[] = [
    { key: 'expand', title: '', width: 'w-[52px]', filterable: false, sortable: false },
    { key: 'projectName', title: '项目', strong: true, filterType: 'text', text: (r) => r.projectName || r.proj, filterValue: (r) => r.projectName || r.proj, tip: (r) => r.proj },
  ]
  if (!hidden.includes('customerShort')) {
    out.push({ key: 'customerShort', title: '客户简称', filterType: 'enum', text: (r) => r.customerShort || '—', filterValue: (r) => r.customerShort || '' })
  }
  out.push(
    { key: 'industry', title: '行业', filterType: 'enum', text: (r) => r.industry || '—', filterValue: (r) => r.industry || '' },
    { key: 'owner', title: '负责人', filterType: 'enum', text: (r) => r.owner || '—', filterValue: (r) => r.owner || '' },
    { key: 'businessMonths', title: '业务月份', filterType: 'multi', text: (r) => r.businessMonths.join('、') || '—', filterValues: (r) => r.businessMonths },
    { key: 'accountingState', title: '核算状态', filterType: 'enum', text: (r) => r.forecast.accountingStateText || '—', filterValue: (r) => r.forecast.accountingStateText || '' },
  )
  const defs: [string, string][] = [
    ['revenueLatestAmount', '收入最新预计'], ['expectedBalanceAmount', '预计结余'],
    ['projectReceivable', '项目应收'], ['customerReceived', '客户回款'],
    ['supplierPayable', '供应商应付'], ['supplierPaid', '供应商实付(项目口径)'],
    ['otherPayable', '其他应付'], ['projectPayable', '项目应付'],
    ['internalBaseCost', '内部基地成本'],
    ['dualDiff', '双侧结算差额'], ['projectBalance', '项目结余'],
    ['projectUnsettled', '项目未付清结算金额'],
  ]
  for (const [key, title] of defs) if (!hidden.includes(key)) out.push(amountCol(key, title))
  out.push({ key: 'abnormalCategories', title: '异常提示', filterType: 'multi', text: (r) => r.abnormalCategories.map(abnormalText).join('、') || '—', filterValues: (r) => r.abnormalCategories.map(abnormalText) })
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
const EXPAND_FORECAST: [string, string][] = [
  ['revenueOriginalAmount', '收入原预计'], ['revenueConfirmedAmount', '收入已确认'],
  ['revenueRemainingAmount', '收入剩余预估'], ['revenueLatestAmount', '收入最新预计'],
  ['revenueDeviationAmount', '收入偏差'], ['expenseOriginalAmount', '支出原预计'],
  ['expenseConfirmedAmount', '支出已确认'], ['internalBaseCostAmount', '内部基地成本(全期)'],
  ['expenseRemainingAmount', '支出剩余预估'],
  ['expenseLatestAmount', '支出最新预计'], ['expenseDeviationAmount', '支出偏差'],
  ['expectedBalanceAmount', '预计结余'],
]

const rowKey = (row: OperatingProjectRow): string => row.proj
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
    :rows="OPERATING_ROWS"
    :row-key="rowKey"
    min-width="min-w-[1900px]"
    empty-text="当前筛选下无经营总览项目行"
  >
    <template #cell-expand="{ row }">
      <button
        type="button"
        class="btn xs ghost"
        :data-test="`expand-${row.proj}`"
        @click.stop="toggleExpand(rowKey(row))"
      >
        {{ expandedKeys.includes(rowKey(row)) ? '收起' : '展开' }}
      </button>
    </template>
    <template #cell-revenueLatestAmount="{ row }">
      <OperatingAmount
        :value="row.forecast.revenueLatestAmount"
        field="revenueLatestAmount"
        :hidden="OPERATING_HIDDEN.overview"
        label="收入最新预计"
        @drill="emit('drill', row, 'revenueLatestAmount', '收入最新预计')"
      />
    </template>
    <template #cell-expectedBalanceAmount="{ row }">
      <OperatingAmount
        :value="row.forecast.expectedBalanceAmount"
        field="expectedBalanceAmount"
        :hidden="OPERATING_HIDDEN.overview"
        label="预计结余"
        @drill="emit('drill', row, 'expectedBalanceAmount', '预计结余')"
      />
    </template>
    <template #cell-projectReceivable="{ row }">
      <OperatingAmount
        :value="row.period.projectReceivable"
        field="projectReceivable"
        :hidden="OPERATING_HIDDEN.overview"
        label="项目应收"
        @drill="emit('drill', row, 'projectReceivable', '项目应收')"
      />
    </template>
    <template #cell-customerReceived="{ row }">
      <OperatingAmount
        :value="row.period.customerReceived"
        field="customerReceived"
        :hidden="OPERATING_HIDDEN.overview"
        label="客户回款"
        @drill="emit('drill', row, 'customerReceived', '客户回款')"
      />
    </template>
    <template #cell-supplierPayable="{ row }">
      <OperatingAmount
        :value="row.period.supplierPayable"
        field="supplierPayable"
        :hidden="OPERATING_HIDDEN.overview"
        label="供应商应付"
        @drill="emit('drill', row, 'supplierPayable', '供应商应付')"
      />
    </template>
    <template #cell-supplierPaid="{ row }">
      <OperatingAmount
        :value="row.period.supplierPaid"
        field="supplierPaid"
        :hidden="OPERATING_HIDDEN.overview"
        label="供应商实付"
        @drill="emit('drill', row, 'supplierPaid', '供应商实付')"
      />
    </template>
    <template #cell-otherPayable="{ row }">
      <OperatingAmount
        :value="row.period.otherPayable"
        field="otherPayable"
        :hidden="OPERATING_HIDDEN.overview"
        label="其他应付"
        @drill="emit('drill', row, 'otherPayable', '其他应付')"
      />
    </template>
    <template #cell-projectPayable="{ row }">
      <OperatingAmount
        :value="row.period.projectPayable"
        field="projectPayable"
        :hidden="OPERATING_HIDDEN.overview"
        label="项目应付"
        @drill="emit('drill', row, 'projectPayable', '项目应付')"
      />
    </template>
    <template #cell-internalBaseCost="{ row }">
      <OperatingAmount
        :value="row.period.internalBaseCost"
        field="internalBaseCost"
        :hidden="OPERATING_HIDDEN.overview"
        label="内部基地成本"
        @drill="emit('drill', row, 'internalBaseCost', '内部基地成本')"
      />
    </template>
    <template #cell-dualDiff="{ row }">
      <OperatingAmount
        :value="row.period.dualDiff"
        field="dualDiff"
        :hidden="OPERATING_HIDDEN.overview"
        label="双侧结算差额"
        @drill="emit('drill', row, 'dualDiff', '双侧结算差额')"
      />
    </template>
    <template #cell-projectBalance="{ row }">
      <OperatingAmount
        :value="row.period.projectBalance"
        field="projectBalance"
        :hidden="OPERATING_HIDDEN.overview"
        label="项目结余"
        @drill="emit('drill', row, 'projectBalance', '项目结余')"
      />
    </template>
    <template #cell-projectUnsettled="{ row }">
      <OperatingAmount
        :value="row.period.projectUnsettled"
        field="projectUnsettled"
        :hidden="OPERATING_HIDDEN.overview"
        label="项目未付清结算金额"
        @drill="emit('drill', row, 'projectUnsettled', '项目未付清结算金额')"
      />
    </template>
    <template #expand="{ row }">
      <div
        class="grid grid-cols-1 gap-3 px-1 pb-2.5 pt-1 text-[12.5px] md:grid-cols-2 xl:grid-cols-3"
        :data-test="`expand-panel-${row.proj}`"
      >
        <div>
          <div class="mb-1 font-bold text-ink-3">
            全期预估（{{ row.forecast.label || '项目全期' }} · {{ row.forecast.accountingStateText || '—' }}）
          </div>
          <div
            v-for="[field, label] in EXPAND_FORECAST"
            :key="field"
            class="flex justify-between gap-2"
          >
            <template v-if="!OPERATING_HIDDEN.overview.includes(field)">
              <span class="text-ink-3">{{ label }}</span>
              <span class="tabular-nums text-ink-2">{{ operatingMoney((row.forecast as unknown as Record<string, string>)[field]) }}</span>
            </template>
          </div>
          <div class="mt-1 text-ink-3">
            核算状态：{{ row.forecast.accountingStateText || '—' }} · 结果：{{ row.forecast.resultStateText || '—' }}
          </div>
          <div
            v-if="row.forecast.missingSettlementMonths.length"
            class="text-warn"
          >
            未结算月份：{{ row.forecast.missingSettlementMonths.join('、') }}
          </div>
        </div>
        <div>
          <div class="mb-1 font-bold text-ink-3">
            已确认收支与期末余额
          </div>
          <div
            v-for="[field, label] in EXPAND_FIELDS"
            :key="field"
            class="flex justify-between gap-2"
          >
            <template v-if="!OPERATING_HIDDEN.overview.includes(field)">
              <span class="text-ink-3">{{ label }}</span>
              <span class="tabular-nums text-ink-2">{{ operatingMoney((row.period as unknown as Record<string, string>)[field]) }}</span>
            </template>
          </div>
        </div>
        <div>
          <div class="mb-1 font-bold text-ink-3">
            归属与异常提示
          </div>
          <div>客户简称：{{ row.customerShort || '—' }}</div>
          <div>行业：{{ row.industry || '—' }} · 负责人：{{ row.owner || '—' }}</div>
          <div>业务月份：{{ row.businessMonths.join('、') || '—' }}</div>
          <div>异常：{{ row.abnormalCategories.map(abnormalText).join('、') || '无' }}</div>
          <div
            v-if="row.needsVerify"
            class="text-warn"
          >
            待核实：{{ row.pendingVerify.join('、') }}
          </div>
          <div v-if="!OPERATING_HIDDEN.overview.includes('overdueAmount')">
            逾期 {{ row.overdueCount }} 笔 · {{ row.overdueDays }} 天 · 金额 {{ operatingMoney(row.overdueAmount) }}
          </div>
          <div>约定期限内待收 {{ row.pendingCollectionCount }} 笔</div>
        </div>
      </div>
    </template>
  </OaTable>
</template>
