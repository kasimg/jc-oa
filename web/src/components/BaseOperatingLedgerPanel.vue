<script setup lang="ts">
// 基地经营 · 经营台账页签（分列汇总、筛选、CSV 导出、append-only 微调追加与来源追溯；严禁暴露逐人工资）
import { computed, ref, shallowRef, watch } from 'vue'
import { Download, FileSpreadsheet, Plus } from 'lucide-vue-next'
import BaseExpenseDetailDrawer from '@/components/BaseExpenseDetailDrawer.vue'
import BaseInternalSettleDrawer from '@/components/BaseInternalSettleDrawer.vue'
import BaseOperatingAdjustmentDrawer from '@/components/BaseOperatingAdjustmentDrawer.vue'
import BaseOperatingLedgerTraceDrawer from '@/components/BaseOperatingLedgerTraceDrawer.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { cents, moneyDiff, moneySum } from '@/biz/money'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { loadExpenseCategories } from '@/data/baseOperatingExpense'
import {
  BASE_OPERATING_LEDGER_BOOT_TAG,
  LEDGER_RECORDS,
  exportOperatingLedger,
  ledgerRecordTone,
  loadOperatingLedger,
  type BaseOperatingLedgerRecord,
} from '@/data/baseOperatingLedger'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { csvTable, downloadCsv, type CsvCol } from '@/utils/csv'
import { moneyText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  baseId: string
}>()

const auth = useAuthStore()
const canMaintainAdjustment = computed(() => auth.hasPoint(PT['baseoperating.expense']))

const fScopeMode = shallowRef<'current' | 'all'>('current')
const fOnlyDiff = shallowRef(false)
const fKw = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

const adjustOpen = shallowRef(false)
const settleTraceOpen = shallowRef(false)
const traceSettlementId = shallowRef('')
const expenseTraceOpen = shallowRef(false)
const traceExpenseId = shallowRef('')
const summaryTraceOpen = shallowRef(false)
const traceRecord = ref<BaseOperatingLedgerRecord | null>(null)
const exportBusy = shallowRef(false)

const queryBaseId = computed(() => (fScopeMode.value === 'all' ? '' : props.baseId))

const scopeOptions = [
  { v: 'current', t: '当前所选基地' },
  { v: 'all', t: '全部有权基地' },
]

const baseLedgerRows = computed(() => {
  const q = fKw.value.trim()
  return LEDGER_RECORDS.filter((r) => {
    if (fOnlyDiff.value && (r.voided || !r.needPayment || cents(r.diffAmount || '0') === 0)) return false
    if (!q) return true
    return r.code.includes(q) || r.title.includes(q) || r.categoryName.includes(q)
      || r.operatorName.includes(q) || r.baseName.includes(q)
  })
})

const cols = computed<OaCol<BaseOperatingLedgerRecord>[]>(() => [
  { key: 'recordTypeText', title: '来源类型', width: 'w-[105px]', type: 'badge', filterType: 'enum', text: (r) => r.recordTypeText, tone: (r) => ledgerRecordTone(r) },
  { key: 'baseName', title: '基地', width: 'w-[115px]', filterType: 'enum' },
  { key: 'attributionMonth', title: '归属月', width: 'w-[90px]', filterType: 'month', tdClass: 'tabular-nums text-ink-2' },
  { key: 'code', title: '编号/单号', width: 'w-[120px]', filterType: 'text', tdClass: 'font-mono text-[12px]', text: (r) => r.code || '—' },
  { key: 'categoryName', title: '支出分类', width: 'w-[105px]', filterType: 'enum', text: (r) => r.categoryName || '—' },
  { key: 'title', title: '项目 / 考勤组 / 摘要', width: 'w-[220px]', strong: true, filterType: 'text', text: (r) => r.title || '—' },
  { key: 'amount', title: '金额（元）', width: 'w-[110px]', num: true, strong: true, filterType: 'num', filterValue: (r) => r.amount, sortValue: (r) => r.amount, text: (r) => moneyText(r.amount) },
  { key: 'netPaid', title: '净实付（元）', width: 'w-[105px]', num: true, filterType: 'num', filterValue: (r) => (r.netPaid ? r.netPaid : null), sortValue: (r) => (r.netPaid ? r.netPaid : null), text: (r) => (r.netPaid ? moneyText(r.netPaid) : '—') },
  { key: 'diffAmount', title: '差额（元）', width: 'w-[100px]', num: true, filterType: 'num', filterValue: (r) => (r.diffAmount ? r.diffAmount : null), sortValue: (r) => (r.diffAmount ? r.diffAmount : null), text: (r) => (r.diffAmount ? moneyText(r.diffAmount) : '—') },
  { key: 'headcount', title: '人数', width: 'w-[70px]', num: true, filterType: 'num', filterValue: (r) => r.headcount, sortValue: (r) => r.headcount, text: (r) => (r.headcount == null ? '—' : `${r.headcount}人`) },
  { key: 'statusText', title: '状态', width: 'w-[95px]', type: 'badge', filterType: 'enum', text: (r) => r.statusText || '—', tone: (r) => ledgerRecordTone(r) },
  { key: 'operatorName', title: '经办/操作人', width: 'w-[100px]', filterType: 'enum', text: (r) => r.operatorName || '—' },
  { key: 'op', title: '追溯', width: 'w-[90px]', type: 'actions', acts: () => [{ k: 'trace', t: '追溯', icon: 'eye' }] },
])

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseLedgerRows.value, () => cols.value, {
  topFilterKey: () => [queryBaseId.value, fScopeMode.value, fOnlyDiff.value, fKw.value],
})

const summaryCards = computed(() => {
  const rows = filteredRows.value
  const sumBy = (pred: (r: BaseOperatingLedgerRecord) => boolean, pick: (r: BaseOperatingLedgerRecord) => string): string =>
    moneyDiff(moneySum(rows.filter(pred).map(pick)), 0)
  return [
    { label: '内部结算收入', value: sumBy((r) => r.recordType === 'INTERNAL_SETTLE', (r) => r.amount), tone: 'text-ink' },
    { label: '基地薪酬封账', value: sumBy((r) => r.recordType === 'PAYROLL_SEALED', (r) => r.amount), tone: 'text-ink' },
    { label: '薪酬已发放批', value: sumBy((r) => r.recordType === 'PAYROLL_PAY_BATCH' && r.status === '3', (r) => r.amount), tone: 'text-ink' },
    { label: '需付款审批合计', value: sumBy((r) => r.recordType === 'EXPENSE_PAYABLE' && !r.voided, (r) => r.amount), tone: 'text-ink' },
    { label: '累计净实付', value: sumBy((r) => r.recordType === 'EXPENSE_PAYABLE' && !r.voided, (r) => r.netPaid || '0'), tone: 'text-ink' },
    { label: '仅备案金额（单列）', value: sumBy((r) => r.recordType === 'EXPENSE_FILING' && !r.voided, (r) => r.amount), tone: 'text-ink-2' },
    { label: '经营微调合计', value: sumBy((r) => r.recordType === 'ADJUSTMENT', (r) => r.amount), tone: 'text-accent' },
  ]
})

const panelSeq = reqSeq()

async function reload(): Promise<void> {
  if (fScopeMode.value === 'current' && !props.baseId) return
  const seq = panelSeq.next()
  await Promise.all([
    loadExpenseCategories(true).catch(() => {}),
    loadOperatingLedger({ baseId: queryBaseId.value }).catch(() => {}),
  ])
  if (!panelSeq.isLatest(seq)) return
}

watch([() => props.baseId, fScopeMode], () => {
  if (props.baseId || fScopeMode.value === 'all') {
    page.value = 1
    void reload()
  }
}, { immediate: true })

function clearFilters(): void {
  fScopeMode.value = 'current'
  fOnlyDiff.value = false
  fKw.value = ''
  clearColFilters()
}

const LEDGER_CSV_COLS: CsvCol<BaseOperatingLedgerRecord>[] = [
  { head: '来源类型', cell: (r) => r.recordTypeText },
  { head: '基地', cell: (r) => r.baseName },
  { head: '归属月', cell: (r) => r.attributionMonth },
  { head: '编号/单号', cell: (r) => r.code },
  { head: '支出分类', cell: (r) => r.categoryName },
  { head: '项目/考勤组/摘要', cell: (r) => r.title },
  { head: '金额(元)', cell: (r) => r.amount },
  { head: '净实付(元)', cell: (r) => r.netPaid },
  { head: '差额(元)', cell: (r) => r.diffAmount },
  { head: '人数', cell: (r) => (r.headcount == null ? '' : String(r.headcount)) },
  { head: '状态', cell: (r) => r.statusText },
  { head: '经办/操作人', cell: (r) => r.operatorName },
]

async function onExport(): Promise<void> {
  if (exportBusy.value) return
  if (hasActiveColFilters.value || fOnlyDiff.value || fKw.value.trim()) {
    downloadCsv('基地经营台账.csv', csvTable(LEDGER_CSV_COLS, filteredRows.value))
    toast('已导出 基地经营台账.csv')
    return
  }
  exportBusy.value = true
  await submitWithToast(
    () => exportOperatingLedger({ baseId: queryBaseId.value }),
    '已导出 基地经营台账.csv',
  )
  exportBusy.value = false
}

function onRowAction(row: BaseOperatingLedgerRecord, key: string): void {
  if (key !== 'trace') return
  if (row.recordType === 'INTERNAL_SETTLE') {
    traceSettlementId.value = row.sourceId
    settleTraceOpen.value = true
    return
  }
  if (row.recordType === 'EXPENSE_PAYABLE' || row.recordType === 'EXPENSE_FILING') {
    traceExpenseId.value = row.sourceId
    expenseTraceOpen.value = true
    return
  }
  traceRecord.value = row
  summaryTraceOpen.value = true
}
const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'bo-ledger-export', label: '导出 CSV', icon: Download, disabled: exportBusy.value || !filteredRows.value.length, onClick: () => { void onExport() } },
  ]
  if (canMaintainAdjustment.value) {
    items.push({ id: 'bo-ledger-adjust', label: '追加经营微调', icon: Plus, primary: true, onClick: () => { adjustOpen.value = true } })
  }
  return items
}))
</script>

<template>
  <div class="space-y-3">
    <DataLoadBanner
      :tag="BASE_OPERATING_LEDGER_BOOT_TAG"
      :retry="reload"
    />

    <div class="rounded-[10px] border border-line bg-panel px-4 py-3 space-y-3">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="text-[12.5px] text-ink-3">
          原始台账严格按来源分列呈现（共 <span class="font-semibold text-ink tabular-nums">{{ filteredRows.length }}</span> 笔）；薪酬仅展示考勤组/发放批汇总，不暴露逐人工资
        </div>
        <div
          v-if="!hasTopbarActions"
          class="flex flex-wrap items-center gap-2"
        >
          <button
            class="btn sm"
            :disabled="exportBusy || !filteredRows.length"
            @click="onExport"
          >
            <Download class="mr-1 h-3.5 w-3.5" /> 导出 CSV
          </button>
          <button
            v-if="canMaintainAdjustment"
            class="btn primary sm"
            @click="adjustOpen = true"
          >
            <Plus class="mr-1 h-3.5 w-3.5" /> 追加经营微调
          </button>
        </div>
      </div>

      <div class="grid grid-cols-2 gap-2.5 sm:grid-cols-4 lg:grid-cols-7">
        <div
          v-for="card in summaryCards"
          :key="card.label"
          class="rounded-[8px] border border-line bg-bg px-3 py-2"
        >
          <div class="text-[11.5px] text-ink-3">
            {{ card.label }}
          </div>
          <div
            class="mt-0.5 text-[15px] font-bold tabular-nums"
            :class="card.tone"
          >
            {{ moneyText(card.value) }} 元
          </div>
        </div>
      </div>
    </div>

    <ListPane
      v-model:search="fKw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜编号 / 项目 / 摘要 / 经办人…"
      :cols="cols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :has-extra-active="fOnlyDiff || fScopeMode !== 'current'"
      :row-key="(r: BaseOperatingLedgerRecord) => r.recordKey"
      empty-text="当前筛选条件下暂无经营台账记录"
      @reset="clearFilters"
      @act="onRowAction"
    >
      <template #top-left>
        <div class="flex items-center gap-2">
          <OaSelect
            v-model="fScopeMode"
            class="w-[150px]"
            size="md"
            :options="scopeOptions"
          />
          <button
            type="button"
            class="btn h-9"
            :class="fOnlyDiff ? 'primary' : ''"
            @click="fOnlyDiff = !fOnlyDiff"
          >
            仅看存在差额
          </button>
        </div>
      </template>
      <template #empty>
        <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
          <FileSpreadsheet class="h-5 w-5 text-accent" />
        </div>
        <div class="mt-2.5 text-[13px] font-semibold text-ink">
          暂无经营台账记录
        </div>
        <p class="mt-1 text-[12px] text-ink-3">
          可调整归属月、来源类型、分类或「仅看存在差额」条件重新筛选
        </p>
      </template>
    </ListPane>

    <BaseOperatingAdjustmentDrawer
      v-model:open="adjustOpen"
      :default-base-id="baseId"
      @saved="reload"
    />
    <BaseInternalSettleDrawer
      v-model:open="settleTraceOpen"
      :settlement-id="traceSettlementId"
      @changed="reload"
    />
    <BaseExpenseDetailDrawer
      v-model:open="expenseTraceOpen"
      :expense-id="traceExpenseId"
      :can-maintain-expense="false"
      @changed="reload"
    />
    <BaseOperatingLedgerTraceDrawer
      v-model:open="summaryTraceOpen"
      :record="traceRecord"
    />
  </div>
</template>
