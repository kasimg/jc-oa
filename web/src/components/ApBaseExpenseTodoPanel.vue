<script setup lang="ts">
// AP 基地支出付款待办面板（有效需付款基地支出原单 + 累计净实付 − 审批额实时差额驱动 + 停止/恢复跟进）
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import { Download } from 'lucide-vue-next'
import ApBaseExpensePayDrawer from '@/components/ApBaseExpensePayDrawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { moneySum } from '@/biz/money'
import { loadOperatingBases } from '@/data/baseOperating'
import {
  BASE_EXPENSE_AP_TODOS,
  baseExpenseLedgerCsv,
  baseExpensePaymentTone,
  loadBaseExpenseApTodo,
  type BaseExpenseRow,
} from '@/data/baseOperatingExpense'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { moneyText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const emit = defineEmits<{ changed: [] }>()
const auth = useAuthStore()
const canPay = computed(() => auth.hasPoint(PT['baseoperating.payment']))

const fKw = shallowRef('')
const fMonth = shallowRef('')
const fHasDiff = shallowRef(false)
const scopeOpts = ref<string[]>([])

const drawerOpen = shallowRef(false)
const detailId = shallowRef('')
const todoSeq = reqSeq()

const page = shallowRef(1)
const pageSize = shallowRef(20)

const cols = computed<OaCol<BaseExpenseRow>[]>(() => [
  { key: 'code', title: '单号', width: 'w-[118px]', filterType: 'text', tdClass: 'font-mono text-[12.5px]', strong: true },
  { key: 'baseName', title: '基地', width: 'w-[100px]', filterType: 'enum' },
  { key: 'categoryName', title: '支出分类', width: 'w-[96px]', filterType: 'enum' },
  { key: 'payeeName', title: '收款方', width: 'w-[120px]', filterType: 'enum', text: (r) => r.payeeName || '—', filterValue: (r) => r.payeeName || '' },
  { key: 'attributionMonth', title: '归属月', width: 'w-[82px]', filterType: 'month', tdClass: 'tabular-nums text-ink-2' },
  { key: 'amount', title: '审批金额（元）', width: 'w-[110px]', num: true, strong: true, filterType: 'num', text: (r) => moneyText(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'netPaid', title: '累计净实付（元）', width: 'w-[112px]', num: true, filterType: 'num', text: (r) => moneyText(r.netPaid), filterValue: (r) => r.netPaid, sortValue: (r) => r.netPaid },
  { key: 'diffAmount', title: '差额（元）', width: 'w-[105px]', num: true, strong: true, filterType: 'num', text: (r) => moneyText(r.diffAmount), filterValue: (r) => r.diffAmount, sortValue: (r) => r.diffAmount },
  {
    key: 'paymentStatus',
    title: '付款状态',
    width: 'w-[86px]',
    type: 'badge',
    filterType: 'enum',
    text: (r) => r.paymentStatus || '—',
    tone: (r) => baseExpensePaymentTone(r.paymentStatus),
  },
  {
    key: 'followUpStopped',
    title: '跟进状态',
    width: 'w-[92px]',
    type: 'badge',
    filterType: 'enum',
    text: (r) => (r.followUpStopped ? '已停止跟进' : '跟进中'),
    tone: (r) => (r.followUpStopped ? 'mute' : 'up'),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[138px]',
    type: 'actions',
    acts: () => [
      { k: 'detail', t: canPay.value ? '详情 / 付款' : '详情', icon: canPay.value ? 'banknote' : 'eye', primary: canPay.value } as OaRowAct,
    ],
  },
])

const baseTodoRows = computed(() => {
  let rows = [...BASE_EXPENSE_AP_TODOS]
  const q = fKw.value.trim().toLowerCase()
  if (q) {
    rows = rows.filter((r) =>
      [r.code, r.categoryName, r.payeeName, r.reason, r.baseName].some((s) => s.toLowerCase().includes(q)))
  }
  if (fHasDiff.value) rows = rows.filter((r) => r.diffAmount !== '0.00' && r.diffAmount !== '0' && r.diffAmount !== '')
  return rows
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseTodoRows.value, () => cols.value, {
  topFilterKey: () => [fKw.value, fMonth.value, fHasDiff.value, scopeOpts.value.join(','), BASE_EXPENSE_AP_TODOS.length],
})

const filteredTotals = computed(() => ({
  approvedTotal: moneySum(filteredRows.value.map((r) => r.amount)),
  netPaidTotal: moneySum(filteredRows.value.map((r) => r.netPaid)),
  diffTotal: moneySum(filteredRows.value.map((r) => r.diffAmount)),
}))

async function reload(): Promise<void> {
  page.value = 1
  const seq = todoSeq.next()
  await loadBaseExpenseApTodo({
    month: fMonth.value.trim(),
    hasDiff: fHasDiff.value ? 'true' : '',
    includeStopped: scopeOpts.value.includes('stopped'),
    includeSettled: scopeOpts.value.includes('settled'),
  }).catch(() => {})
  if (!todoSeq.isLatest(seq)) return
}

watch(scopeOpts, () => {
  void reload()
})

function toggleHasDiff(): void {
  fHasDiff.value = !fHasDiff.value
  void reload()
}

function resetFilters(): void {
  fKw.value = ''
  fMonth.value = ''
  fHasDiff.value = false
  scopeOpts.value = []
  clearColFilters()
  void reload()
}

function onRowAct(row: BaseExpenseRow): void {
  detailId.value = row.id
  drawerOpen.value = true
}

function onDrawerChanged(): void {
  void reload()
  emit('changed')
}

function exportCsv(): void {
  downloadCsv('基地支出付款待办.csv', baseExpenseLedgerCsv(filteredRows.value))
  toast('已导出 基地支出付款待办.csv')
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'ap-base-exp-export', label: '导出 CSV', icon: Download, disabled: !filteredRows.value.length, onClick: exportCsv },
]))

onMounted(() => {
  void loadOperatingBases().catch(() => {})
  void reload()
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col space-y-2.5">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-line bg-panel px-4 py-2.5 text-[12.5px]">
      <div class="flex flex-wrap items-center gap-5">
        <div>
          <span class="text-ink-3">审批金额合计：</span>
          <span class="font-bold tabular-nums text-ink">{{ moneyText(filteredTotals.approvedTotal) }} 元</span>
        </div>
        <div>
          <span class="text-ink-3">累计净实付：</span>
          <span class="font-bold tabular-nums text-ink">{{ moneyText(filteredTotals.netPaidTotal) }} 元</span>
        </div>
        <div>
          <span class="text-ink-3">当前差额合计：</span>
          <span class="font-bold tabular-nums text-warn">{{ moneyText(filteredTotals.diffTotal) }} 元</span>
        </div>
      </div>
      <div class="flex flex-wrap items-center gap-3">
        <OaChoiceField
          v-model="scopeOpts"
          type="check"
          layout="row"
          :options="[
            { v: 'stopped', t: '显示已停止跟进' },
            { v: 'settled', t: '显示已对平' },
          ]"
        />
        <button
          v-if="!hasTopbarActions"
          class="btn sm"
          :disabled="!filteredRows.length"
          @click="exportCsv"
        >
          <Download class="mr-1 h-3.5 w-3.5" /> 导出 CSV
        </button>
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
      search-placeholder="搜单号 / 分类 / 收款方 / 事由…"
      :has-extra-active="Boolean(fMonth.trim() || fHasDiff || scopeOpts.length)"
      :cols="cols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BaseExpenseRow) => r.id"
      empty-text="当前没有符合条件的基地支出付款待办"
      @reset="resetFilters"
      @act="onRowAct"
    >
      <template #top-left>
        <div class="flex flex-wrap items-center gap-2">
          <input
            v-model="fMonth"
            class="inp h-9 w-[132px]"
            placeholder="归属月 yyyy-MM"
            @keydown.enter="reload"
          >
          <button
            type="button"
            class="btn h-9"
            @click="reload"
          >
            查询
          </button>
          <button
            type="button"
            class="tag-chip cursor-pointer font-semibold transition-colors"
            :class="fHasDiff ? 'border-accent bg-accent-soft text-accent' : 'hover:border-line-2'"
            @click="toggleHasDiff"
          >
            仅看有差额
          </button>
        </div>
      </template>
    </ListPane>

    <ApBaseExpensePayDrawer
      v-model:open="drawerOpen"
      :expense-id="detailId"
      @changed="onDrawerChanged"
    />
  </div>
</template>
