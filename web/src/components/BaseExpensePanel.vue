<script setup lang="ts">
// 基地经营 · 单基地支出页签（分类字典、需付款审批申请与复制重提、仅备案直录与分列汇总）
import { computed, ref, shallowRef, watch } from 'vue'
import { BookOpen, Download, FilePlus2, Receipt, Send } from 'lucide-vue-next'
import BaseExpenseApplyDrawer from '@/components/BaseExpenseApplyDrawer.vue'
import BaseExpenseCategoryDrawer from '@/components/BaseExpenseCategoryDrawer.vue'
import BaseExpenseDetailDrawer from '@/components/BaseExpenseDetailDrawer.vue'
import BaseExpenseFilingDrawer from '@/components/BaseExpenseFilingDrawer.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { moneyDiff, moneySum } from '@/biz/money'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  OPERATING_EXPENSES,
  baseExpenseLedgerCsv,
  copyDraftFromExpense,
  loadExpenseCategories,
  loadOperatingExpenses,
  type BaseExpenseApprovalDraft,
  type BaseExpenseDetail,
  type BaseExpenseRow,
} from '@/data/baseOperatingExpense'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { moneyText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  baseId: string
  baseName: string
}>()

const auth = useAuthStore()
const canMaintainExpense = computed(() => auth.hasPoint(PT['baseoperating.expense']))

const fKw = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

const categoryOpen = shallowRef(false)
const filingOpen = shallowRef(false)
const editFilingRow = ref<BaseExpenseRow | null>(null)
const applyOpen = shallowRef(false)
const copyDraft = ref<BaseExpenseApprovalDraft | null>(null)
const detailOpen = shallowRef(false)
const detailId = shallowRef('')

const baseExpenses = computed(() => {
  const q = fKw.value.trim()
  if (!q) return OPERATING_EXPENSES
  return OPERATING_EXPENSES.filter((r) =>
    r.code.includes(q) || r.categoryName.includes(q) || r.reason.includes(q) || r.payeeName.includes(q))
})

const cols = computed<OaCol<BaseExpenseRow>[]>(() => [
  { key: 'code', title: '单号', width: 'w-[125px]', filterType: 'text', tdClass: 'font-mono text-[12.5px]', strong: true },
  {
    key: 'modeText',
    title: '类型',
    width: 'w-[96px]',
    type: 'badge',
    filterType: 'enum',
    text: (r) => r.modeText,
    tone: (r) => (r.needPayment ? 'up' : 'mute'),
  },
  { key: 'categoryName', title: '支出分类', width: 'w-[115px]', filterType: 'enum' },
  { key: 'amount', title: '审批/登记（元）', width: 'w-[115px]', num: true, strong: true, filterType: 'num', filterValue: (r) => r.amount, sortValue: (r) => r.amount, text: (r) => moneyText(r.amount) },
  { key: 'netPaid', title: '净实付（元）', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => (r.needPayment ? r.netPaid : null), sortValue: (r) => (r.needPayment ? r.netPaid : null), text: (r) => (r.needPayment ? moneyText(r.netPaid) : '—') },
  { key: 'diffAmount', title: '差额（元）', width: 'w-[105px]', num: true, filterType: 'num', filterValue: (r) => (r.needPayment ? r.diffAmount : null), sortValue: (r) => (r.needPayment ? r.diffAmount : null), text: (r) => (r.needPayment ? moneyText(r.diffAmount) : '—') },
  {
    key: 'paymentStatus',
    title: '付款进度',
    width: 'w-[92px]',
    filterType: 'enum',
    filterValue: (r) => (r.needPayment ? (r.paymentStatus || '') : ''),
    text: (r) => (r.needPayment ? (r.paymentStatus || '—') : '—'),
  },
  { key: 'occurredOn', title: '发生日期', width: 'w-[110px]', filterType: 'date', tdClass: 'tabular-nums text-ink-2' },
  { key: 'attributionMonth', title: '归属月', width: 'w-[90px]', filterType: 'month', tdClass: 'tabular-nums text-ink-2' },
  { key: 'reason', title: '事由 / 收款方', width: 'w-[220px]', filterType: 'text', text: (r) => (r.payeeName ? `${r.reason}（${r.payeeName}）` : r.reason) },
  {
    key: 'voided',
    title: '状态',
    width: 'w-[86px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => (r.voided ? '已作废' : '有效'),
    text: (r) => (r.voided ? '已作废' : '有效'),
    tone: (r) => (r.voided ? 'down' : 'up'),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[165px]',
    type: 'actions',
    acts: (r) => [
      { k: 'detail', t: '详情', icon: 'eye' },
      ...(r.needPayment ? ([{ k: 'copy', t: '复制原单', icon: 'copy' }] as OaRowAct[]) : []),
      ...(!r.needPayment && !r.voided && canMaintainExpense.value
        ? ([{ k: 'edit', t: '修改', icon: 'pencil' }] as OaRowAct[])
        : []),
    ],
  },
])

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseExpenses.value, () => cols.value, {
  topFilterKey: () => [props.baseId, fKw.value],
})

const totals = computed(() => {
  const valid = filteredRows.value.filter((r) => !r.voided)
  const payable = valid.filter((r) => r.needPayment)
  const filing = valid.filter((r) => !r.needPayment)
  return {
    payableTotal: moneyDiff(moneySum(payable.map((r) => r.amount)), 0),
    netPaidTotal: moneyDiff(moneySum(payable.map((r) => r.netPaid)), 0),
    filingTotal: moneyDiff(moneySum(filing.map((r) => r.amount)), 0),
  }
})

const panelSeq = reqSeq()

async function reload(): Promise<void> {
  if (!props.baseId) return
  const seq = panelSeq.next()
  await Promise.all([
    loadExpenseCategories(true).catch(() => {}),
    loadOperatingExpenses({ baseId: props.baseId }).catch(() => {}),
  ])
  if (!panelSeq.isLatest(seq)) return
}

watch(() => props.baseId, (id) => {
  if (id) {
    page.value = 1
    void reload()
  }
}, { immediate: true })

function clearFilters(): void {
  fKw.value = ''
  clearColFilters()
}

function exportLedger(): void {
  downloadCsv('基地支出台账.csv', baseExpenseLedgerCsv(filteredRows.value))
  toast('已导出 基地支出台账.csv')
}

function openCreateFiling(): void {
  editFilingRow.value = null
  filingOpen.value = true
}

function openApplyNew(): void {
  copyDraft.value = null
  applyOpen.value = true
}

function openCopyFrom(row: BaseExpenseRow): void {
  copyDraft.value = copyDraftFromExpense(row)
  detailOpen.value = false
  applyOpen.value = true
}

function openEditFiling(row: BaseExpenseRow): void {
  editFilingRow.value = row
  detailOpen.value = false
  filingOpen.value = true
}

function onRowAction(row: BaseExpenseRow, key: string): void {
  if (key === 'detail') {
    detailId.value = row.id
    detailOpen.value = true
    return
  }
  if (key === 'copy') {
    openCopyFrom(row)
    return
  }
  if (key === 'edit') {
    openEditFiling(row)
  }
}

function onDetailEditFiling(d: BaseExpenseDetail): void {
  openEditFiling(d)
}

function onDetailCopy(d: BaseExpenseDetail): void {
  openCopyFrom(d)
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'bo-exp-export', label: '导出 CSV', icon: Download, disabled: !filteredRows.value.length, onClick: exportLedger },
  ]
  if (canMaintainExpense.value) {
    items.push(
      { id: 'bo-exp-cat', label: '支出分类字典', icon: BookOpen, secondary: true, onClick: () => { categoryOpen.value = true } },
      { id: 'bo-exp-filing', label: '登记仅备案支出', icon: FilePlus2, onClick: openCreateFiling },
      { id: 'bo-exp-apply', label: '发起付款支出审批', icon: Send, primary: true, onClick: openApplyNew },
    )
  }
  return items
}))
</script>

<template>
  <div class="space-y-3">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="flex flex-wrap items-center gap-6 text-[13px]">
        <div>
          <span class="text-ink-3">需付款审批合计：</span>
          <span class="font-bold tabular-nums text-ink">{{ moneyText(totals.payableTotal) }} 元</span>
        </div>
        <div>
          <span class="text-ink-3">累计净实付：</span>
          <span class="font-bold tabular-nums text-ink">{{ moneyText(totals.netPaidTotal) }} 元</span>
        </div>
        <div>
          <span class="text-ink-3">仅备案金额合计（单列不进 AP）：</span>
          <span class="font-bold tabular-nums text-ink-2">{{ moneyText(totals.filingTotal) }} 元</span>
        </div>
      </div>
      <div
        v-if="!hasTopbarActions"
        class="flex flex-wrap items-center gap-2"
      >
        <button
          class="btn sm"
          :disabled="!filteredRows.length"
          @click="exportLedger"
        >
          <Download class="mr-1 h-3.5 w-3.5" /> 导出 CSV
        </button>
        <template v-if="canMaintainExpense">
          <button
            class="btn sm"
            @click="categoryOpen = true"
          >
            <BookOpen class="mr-1 h-3.5 w-3.5" /> 支出分类字典
          </button>
          <button
            class="btn sm"
            @click="openCreateFiling"
          >
            <FilePlus2 class="mr-1 h-3.5 w-3.5" /> 登记仅备案支出
          </button>
          <button
            class="btn primary sm"
            @click="openApplyNew"
          >
            <Send class="mr-1 h-3.5 w-3.5" /> 发起付款支出审批
          </button>
        </template>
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
      search-placeholder="搜单号 / 分类 / 事由 / 收款方…"
      :cols="cols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BaseExpenseRow) => r.id"
      empty-text="当前基地暂无支出记录"
      @reset="clearFilters"
      @act="onRowAction"
    >
      <template #empty>
        <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
          <Receipt class="h-5 w-5 text-accent" />
        </div>
        <div class="mt-2.5 text-[13px] font-semibold text-ink">
          暂无单基地支出记录
        </div>
        <p class="mt-1 text-[12px] text-ink-3">
          需财务付款请走固定「基地支出申请表」审批；已付费用走「仅备案」直接登记
        </p>
      </template>
    </ListPane>

    <BaseExpenseCategoryDrawer
      v-model:open="categoryOpen"
      @changed="reload"
    />
    <BaseExpenseFilingDrawer
      v-model:open="filingOpen"
      :base-id="baseId"
      :base-name="baseName"
      :edit-row="editFilingRow"
      @saved="reload"
    />
    <BaseExpenseApplyDrawer
      v-model:open="applyOpen"
      :default-base-id="baseId"
      :copy-draft="copyDraft"
      @submitted="reload"
    />
    <BaseExpenseDetailDrawer
      v-model:open="detailOpen"
      :expense-id="detailId"
      :can-maintain-expense="canMaintainExpense"
      @edit-filing="onDetailEditFiling"
      @copy-expense="onDetailCopy"
      @changed="reload"
    />
  </div>
</template>
