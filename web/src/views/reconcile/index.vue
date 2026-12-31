<script setup lang="ts">
// 项目月度对账台账 /reconcile (reconcile ticket 08/09) — 只读查询页:
// 双签「对账看板」(月度趋势/客户汇总/供应商汇总, 跨月发生额累加、余额取期末) +「项目明细」
// (项目×自然月合并五项入账金额与差额/余额); 筛选走后端读键 (reconcileLedger / reconcileEntitySummary /
// settleSupplierBalances); 行点击下钻客户结算期、发票与开票主体、应收与回款、供应商申请/结算单/付款流水、时间线。
// 万元切换仅展示换算 (原始入账金额可随时切回/看详情); 导出走同口径服务端 xlsx (服务端权限/范围/脱敏现裁).
// 权限、数据范围、字段脱敏全由服务端裁好; 页面按 hiddenColumns 隐列, 非金额角色不渲染客户分节.
import { computed, reactive, ref, shallowRef } from 'vue'
import { BookOpen, Download, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSearch from '@/components/OaSearch.vue'
import ReconcileBoardPanel from '@/components/SettleReconcileBoardPanel.vue'
import ReconcileDetailBody from './ReconcileDetailBody.vue'
import Drawer from '@/components/Drawer.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { tableFilterPayload } from '@/biz/tableFilter'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { PT } from '@/permPoints'
import {
  RECONCILE_MONEY_COLS, reconcileAmount, reconcileCustomerMoney, reconcileMoney,
  reconcileMoneyTip, reconcileProjectTotal, reconcileSettlementText, reconcileStateTone,
  reconcileVerifyText, reconcileVerifyTone, type ReconcileMoneyKey,
} from '@/biz/reconcile'
import {
  EMPTY_RECONCILE_FILTERS, RECONCILE_DETAIL, RECONCILE_HIDDEN, RECONCILE_ROWS,
  RECONCILE_SUMMARY, RECONCILE_SUPPLIERS, RECONCILE_SUPPLIERS_STATE,
  exportReconcileXlsx, loadReconcile, loadReconcileDetail, loadReconcileSummary,
  loadReconcileSuppliers,
  type ReconcileFilters, type ReconcileRow, type ReconcileUnit,
} from '@/data/reconcile'
import { BOOT_ERRORS } from '@/data/helpers'

const auth = useAuthStore()
const unit = ref<ReconcileUnit>('yuan')
const TABS = [
  { key: 'board', label: '对账看板' },
  { key: 'ledger', label: '项目明细' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('board')

function selectTab(key: TabKey): void {
  tab.value = key
}

const filters = reactive<ReconcileFilters>({ ...EMPTY_RECONCILE_FILTERS })
const kw = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const detailOpen = ref(false)
const summaryOpen = ref(false)

async function reloadReconcile(): Promise<void> {
  await Promise.all([
    loadReconcile({ ...filters }),
    loadReconcileSummary({ ...filters }),
    loadReconcileSuppliers({ ...filters }),
  ])
}

function applyFilter(): void {
  page.value = 1
  void reloadReconcile()
}

function resetFilter(): void {
  Object.assign(filters, EMPTY_RECONCILE_FILTERS)
  kw.value = ''
  clearColFilters()
  page.value = 1
  void reloadReconcile()
}

/** 导出当前筛选结果 (与页面同口径; 点闸在页头按钮, 服务端写闸 + 范围/脱敏现裁) */
async function exportFiltered(): Promise<void> {
  try {
    const name = await exportReconcileXlsx({ ...filters, ...tableFilterPayload(colFilters.value, sort.value) })
    toast(`已导出 ${name}`)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

const MONEY_KEYS = new Set<string>(RECONCILE_MONEY_COLS.map((c) => c.key))

/** KeepAlive 露面真重拉 (含首挂): 按当前筛选重发台账 + 主体汇总 */
useKeepAliveRefresh(() => void reloadReconcile())

function moneyNumVal(v: string | null | undefined, gated = false, settled = true): string | null {
  if (gated && !settled) return null
  if (v === null || v === undefined || v === '') return null
  return reconcileAmount(v, unit.value)
}

const baseColumns = computed<OaCol<ReconcileRow>[]>(() => [
  { key: 'month', title: '统计月', width: 'w-[92px]', filterType: 'month', tdClass: 'whitespace-nowrap', text: (r) => r.month || '—', filterValue: (r) => r.month || '' },
  { key: 'proj', title: '项目编号', width: 'w-[120px]', strong: true, filterType: 'text', text: (r) => r.proj || '—', filterValue: (r) => r.proj || '' },
  { key: 'projectName', title: '项目名称', width: 'w-[150px]', filterType: 'text', tdClass: 'max-w-[150px] truncate', text: (r) => r.projectName || '—', tip: (r) => r.projectName, filterValue: (r) => r.projectName || '' },
  { key: 'customerShort', title: '客户', width: 'w-[140px]', filterType: 'enum', tdClass: 'max-w-[140px] truncate', text: (r) => r.customerName || r.customerShort || r.customer || '—', tip: (r) => r.customerName || r.customerShort, filterValue: (r) => r.customerName || r.customerShort || r.customer || '' },
  { key: 'industry', title: '行业', width: 'w-[90px]', filterType: 'enum', text: (r) => r.industry || '—', filterValue: (r) => r.industry || '' },
  { key: 'tags', title: '标签', width: 'w-[120px]', filterType: 'multi', text: (r) => r.tags.join('、') || '—', filterValues: (r) => r.tags },
  { key: 'owner', title: '负责人', width: 'w-[96px]', filterType: 'enum', text: (r) => r.owner || '—', filterValue: (r) => r.owner || '' },
  { key: 'pm', title: '项目经理', width: 'w-[96px]', filterType: 'enum', text: (r) => r.pm || '—', filterValue: (r) => r.pm || '' },
  {
    key: 'customerSettlementState', title: '客户结算', width: 'w-[90px]', type: 'badge', filterType: 'enum',
    text: (r) => reconcileSettlementText(r.customerSettled, r.customerSettlementState),
    tone: (r) => reconcileStateTone(reconcileSettlementText(r.customerSettled, r.customerSettlementState)),
  },
  {
    key: 'projectReceivable', title: '项目应收', width: 'w-[110px]', num: true, filterType: 'num',
    text: (r) => reconcileCustomerMoney(r, r.projectReceivable, unit.value),
    filterValue: (r) => moneyNumVal(r.projectReceivable, true, r.customerSettled),
    sortValue: (r) => moneyNumVal(r.projectReceivable, true, r.customerSettled),
    tip: (r) => r.customerSettled ? reconcileMoneyTip(r.projectReceivable, unit.value) : '缺少客户结算，明确显示未结算',
  },
  {
    key: 'ourInvoiced', title: '我方开票金额', width: 'w-[120px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.ourInvoiced, unit.value),
    filterValue: (r) => moneyNumVal(r.ourInvoiced),
    sortValue: (r) => moneyNumVal(r.ourInvoiced),
    tip: (r) => reconcileMoneyTip(r.ourInvoiced, unit.value),
  },
  {
    key: 'customerReceived', title: '客户回款', width: 'w-[110px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.customerReceived, unit.value),
    filterValue: (r) => moneyNumVal(r.customerReceived),
    sortValue: (r) => moneyNumVal(r.customerReceived),
    tip: (r) => reconcileMoneyTip(r.customerReceived, unit.value),
  },
  {
    key: 'supplierPayable', title: '供应商应付', width: 'w-[115px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.supplierPayable, unit.value),
    filterValue: (r) => moneyNumVal(r.supplierPayable),
    sortValue: (r) => moneyNumVal(r.supplierPayable),
    tip: (r) => reconcileMoneyTip(r.supplierPayable, unit.value),
  },
  {
    key: 'pendingTotal', title: '待结算金额', width: 'w-[115px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.pendingTotal, unit.value),
    filterValue: (r) => moneyNumVal(r.pendingTotal),
    sortValue: (r) => moneyNumVal(r.pendingTotal),
    tip: (r) => reconcileMoneyTip(r.pendingTotal, unit.value),
  },
  {
    key: 'supplierPaid', title: '供应商实付(项目口径)', width: 'w-[160px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.supplierPaid, unit.value),
    filterValue: (r) => moneyNumVal(r.supplierPaid),
    sortValue: (r) => moneyNumVal(r.supplierPaid),
    tip: (r) => reconcileMoneyTip(r.supplierPaid, unit.value),
  },
  {
    key: 'customerSettleMinusPaid', title: '客户结算减实付', width: 'w-[140px]', num: true, filterType: 'num',
    text: (r) => reconcileCustomerMoney(r, r.customerSettleMinusPaid, unit.value),
    filterValue: (r) => moneyNumVal(r.customerSettleMinusPaid, true, r.customerSettled),
    sortValue: (r) => moneyNumVal(r.customerSettleMinusPaid, true, r.customerSettled),
  },
  {
    key: 'receivedMinusPaid', title: '回款减实付', width: 'w-[120px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.receivedMinusPaid, unit.value),
    filterValue: (r) => moneyNumVal(r.receivedMinusPaid),
    sortValue: (r) => moneyNumVal(r.receivedMinusPaid),
    tip: (r) => reconcileMoneyTip(r.receivedMinusPaid, unit.value),
  },
  {
    key: 'dualDiff', title: '双侧结算差额', width: 'w-[125px]', num: true, filterType: 'num',
    text: (r) => reconcileCustomerMoney(r, r.dualDiff, unit.value),
    filterValue: (r) => moneyNumVal(r.dualDiff, true, r.customerSettled),
    sortValue: (r) => moneyNumVal(r.dualDiff, true, r.customerSettled),
  },
  {
    key: 'otherPayable', title: '其他应付', width: 'w-[100px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.otherPayable, unit.value),
    filterValue: (r) => moneyNumVal(r.otherPayable),
    sortValue: (r) => moneyNumVal(r.otherPayable),
    tip: (r) => reconcileMoneyTip(r.otherPayable, unit.value),
  },
  {
    key: 'projectPayable', title: '项目应付', width: 'w-[110px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.projectPayable, unit.value),
    filterValue: (r) => moneyNumVal(r.projectPayable),
    sortValue: (r) => moneyNumVal(r.projectPayable),
    tip: (r) => reconcileMoneyTip(r.projectPayable, unit.value),
  },
  {
    key: 'internalBaseCost', title: '内部基地成本', width: 'w-[115px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.internalBaseCost, unit.value),
    filterValue: (r) => moneyNumVal(r.internalBaseCost),
    sortValue: (r) => moneyNumVal(r.internalBaseCost),
    tip: (r) => reconcileMoneyTip(r.internalBaseCost, unit.value),
  },
  {
    key: 'projectBalance', title: '项目结余', width: 'w-[110px]', num: true, filterType: 'num',
    text: (r) => reconcileCustomerMoney(r, r.projectBalance, unit.value),
    filterValue: (r) => moneyNumVal(r.projectBalance, true, r.customerSettled),
    sortValue: (r) => moneyNumVal(r.projectBalance, true, r.customerSettled),
  },
  {
    key: 'projectUnsettled', title: '项目未付清结算金额', width: 'w-[160px]', num: true, filterType: 'num',
    text: (r) => reconcileMoney(r.projectUnsettled, unit.value),
    filterValue: (r) => moneyNumVal(r.projectUnsettled),
    sortValue: (r) => moneyNumVal(r.projectUnsettled),
    tip: (r) => reconcileMoneyTip(r.projectUnsettled, unit.value),
  },
  {
    key: 'pendingVerify', title: '核实状态', width: 'w-[170px]', type: 'badge', filterType: 'enum',
    text: (r) => reconcileVerifyText(r), tone: (r) => reconcileVerifyTone(r),
  },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[64px]', acts: () => [{ k: 'view', t: '查看来源', icon: 'eye' }] },
])

const columns = computed(() => baseColumns.value.filter((c) => !RECONCILE_HIDDEN.ledger.includes(c.key)))

const baseLedgerRows = computed(() => {
  const q = kw.value.trim().toLowerCase()
  if (!q) return [...RECONCILE_ROWS]
  return RECONCILE_ROWS.filter((r) =>
    [r.proj, r.projectName, r.customerName, r.customerShort, r.customer, r.owner, r.pm, r.industry, r.tags.join(' ')]
      .some((s) => s.toLowerCase().includes(q)))
})

const {
  colFilters,
  sort,
  filteredRows: filteredLedgerRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseLedgerRows.value, () => columns.value, {
  topFilterKey: () => [kw.value, filters.from, filters.to, filters.month, unit.value, RECONCILE_ROWS.length],
})

const projectTotal = computed(() => reconcileProjectTotal(filteredLedgerRows.value))

function footCell(key: string): string {
  if (key === 'month') return '合计'
  if (!MONEY_KEYS.has(key)) return ''
  return reconcileMoney(projectTotal.value[key as ReconcileMoneyKey], unit.value)
}

function openDetail(row: ReconcileRow): void {
  detailOpen.value = true
  RECONCILE_DETAIL.value = null
  void loadReconcileDetail(row.proj, row.month)
}

function onAct(row: ReconcileRow, key: string): void {
  if (key === 'view') openDetail(row)
}

function openSummary(): void {
  summaryOpen.value = true
  void loadReconcileSummary({ ...filters })
}

const detail = computed(() => RECONCILE_DETAIL.value)
const summary = computed(() => RECONCILE_SUMMARY.value)

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    {
      id: 'refresh',
      label: '刷新',
      icon: RefreshCw,
      onClick: () => { void reloadReconcile() },
    },
    {
      id: 'summary',
      label: '主体汇总',
      icon: BookOpen,
      onClick: openSummary,
    },
    {
      id: 'unit',
      label: unit.value === 'wan' ? '切换为元' : '切换为万元',
      secondary: true,
      onClick: () => { unit.value = unit.value === 'wan' ? 'yuan' : 'wan' },
    },
  ]
  if (auth.hasPoint(PT['reconcile.export'])) {
    items.unshift({
      id: 'export',
      label: '导出',
      icon: Download,
      primary: true,
      onClick: () => { void exportFiltered() },
    })
  }
  return items
}))

useFilterRail(computed<FilterRailConfig>(() => {
  const isLedger = tab.value === 'ledger'
  return {
    scopes: TABS.map((t) => ({ key: t.key, label: t.label })),
    activeScope: tab.value,
    onSelectScope: (key) => { selectTab(key as TabKey) },
    searchEnabled: isLedger,
    search: kw.value,
    searchPlaceholder: '搜索项目编号 / 名称 / 客户 / 负责人…',
    onUpdateSearch: (v) => { kw.value = v },
    cols: isLedger ? columns.value : [],
    priorityCols: ['month', 'customerShort', 'owner', 'pm', 'customerSettlementState', 'pendingVerify', 'projectReceivable', 'supplierPayable', 'projectBalance'],
    colFilters: isLedger ? colFilters.value : {},
    conflictCols: isLedger ? conflictCols.value : [],
    facetLoader: isLedger ? facetLoader : undefined,
    onUpdateColFilters: isLedger ? (next) => { colFilters.value = next } : undefined,
    onClearAll: isLedger ? resetFilter : undefined,
  }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="项目月度对账台账" />

    <DataLoadBanner
      tag="reconcile"
      :retry="() => void reloadReconcile()"
    />
    <DataLoadBanner
      tag="reconcileSuppliers"
      :retry="() => void reloadReconcile()"
    />

    <template v-if="true">
      <div
        v-if="tab === 'board'"
        class="flex min-h-0 flex-1 flex-col gap-4 overflow-auto pr-1"
      >
        <div class="card card-pad flex min-h-0 shrink-0 flex-wrap items-center gap-2">
          <OaDateField
            v-model="filters.from"
            class="inp h-9 w-[150px]"
          />
          <span class="text-ink-3">~</span>
          <OaDateField
            v-model="filters.to"
            class="inp h-9 w-[150px]"
          />
          <span class="w-[150px]"><OaSearch
            v-model="filters.month"
            :size="36"
            placeholder="统计月 YYYY-MM"
          /></span>
          <span class="w-[150px]"><OaSearch
            v-model="filters.project"
            :size="36"
            placeholder="项目编号"
          /></span>
          <span class="w-[150px]"><OaSearch
            v-model="filters.customer"
            :size="36"
            placeholder="客户"
          /></span>
          <button
            class="btn"
            type="button"
            @click="applyFilter"
          >
            查询
          </button>
          <button
            class="btn warn"
            type="button"
            @click="resetFilter"
          >
            清空
          </button>
          <span class="ml-auto text-[12px] text-ink-3">
            单位：{{ unit === 'wan' ? '万元' : '元' }}（仅展示换算，原始入账金额不变）
          </span>
        </div>
        <ReconcileBoardPanel
          :rows="RECONCILE_ROWS"
          :suppliers="RECONCILE_SUPPLIERS"
          :hidden="RECONCILE_HIDDEN.ledger"
          :supplier-hidden="RECONCILE_HIDDEN.suppliers"
          :supplier-denied="RECONCILE_SUPPLIERS_STATE.denied"
          :unit="unit"
        />
      </div>

      <div
        v-else
        class="space-y-2"
      >
        <div class="flex flex-wrap items-center gap-2 rounded-[10px] border border-line bg-surface px-3 py-2">
          <OaDateField
            v-model="filters.from"
            class="inp h-9 w-[140px]"
          />
          <span class="text-ink-3">~</span>
          <OaDateField
            v-model="filters.to"
            class="inp h-9 w-[140px]"
          />
          <input
            v-model="filters.month"
            class="inp h-9 w-[140px]"
            placeholder="统计月 YYYY-MM"
            @keydown.enter="applyFilter"
          >
          <button
            type="button"
            class="btn h-9"
            @click="applyFilter"
          >
            查询
          </button>
        </div>
        <ListPane
          v-model:search="kw"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          hide-top-bar
          search-enabled
          search-placeholder="搜索项目编号 / 名称 / 客户 / 负责人…"
          :has-extra-active="Boolean(filters.from || filters.to || filters.month)"
          :cols="columns"
          :rows="filteredLedgerRows"
          :facet-loader="facetLoader"
          :conflict-cols="conflictCols"
          :filter-epoch="filterEpoch"
          :row-key="(r: ReconcileRow) => `${r.month}|${r.proj}`"
          :row-click="openDetail"
          min-width="min-w-[2300px]"
          empty-text="暂无项目月度对账台账行"
          @reset="resetFilter"
          @act="onAct"
        >
          <template #foot>
            <tr v-if="filteredLedgerRows.length">
              <td
                v-for="c in columns"
                :key="c.key"
                :class="c.num ? 'num font-bold' : 'font-bold'"
              >
                {{ footCell(c.key) }}
              </td>
            </tr>
          </template>
        </ListPane>
      </div>
    </template>

    <Drawer
      v-if="detailOpen"
      :open="true"
      :title="detail ? `${detail.projectName || detail.proj} · ${detail.month}` : '对账来源下钻'"
      size="lg"
      module="finance"
      @close="detailOpen = false"
    >
      <template #subtitle>
        项目 {{ detail?.proj || '—' }} · 统计月 {{ detail?.month || '—' }} · 按各业务域自身归月合并
      </template>

      <ReconcileDetailBody :detail="detail" />
    </Drawer>

    <Drawer
      v-if="summaryOpen"
      :open="true"
      title="开票主体 / 打款主体独立汇总"
      size="lg"
      module="finance"
      @close="summaryOpen = false"
    >
      <template #subtitle>
        期间 {{ summary?.from || filters.from || '—' }} ~ {{ summary?.to || filters.to || '—' }}
      </template>
      <div class="space-y-4 text-[13px]">
        <div
          v-if="BOOT_ERRORS.reconcileSummary"
          class="rounded-[10px] border border-line px-4 py-3 text-warn"
        >
          {{ BOOT_ERRORS.reconcileSummary }}
        </div>
        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            开票主体（{{ summary?.byInvoicingEntity.length ?? 0 }}）
          </div>
          <div
            v-for="e in (summary?.byInvoicingEntity ?? [])"
            :key="`${e.entity}|${e.taxId}`"
            class="mt-1 text-ink-2"
          >
            {{ e.entity || '—' }}（税号 {{ e.taxId || '—' }}） · {{ e.invoiceCount }} 张
            · 开票 {{ e.invoiceAmount }} · 关联结算 {{ e.linkedAmount }}
            · 应收 {{ e.receivableAmount }} · 到账 {{ e.receivedAmount }}
          </div>
          <div
            v-if="!(summary?.byInvoicingEntity ?? []).length"
            class="text-ink-3"
          >
            无开票主体数据
          </div>
        </div>
        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            打款主体（{{ summary?.byPayerEntity.length ?? 0 }}）
          </div>
          <div
            v-for="p in (summary?.byPayerEntity ?? [])"
            :key="p.payer"
            class="mt-1 text-ink-2"
          >
            {{ p.payer || '—' }} · 已结算申请 {{ p.settledApplyCount }} 笔 / {{ p.settledApplyAmount }}
            · 待结算 {{ p.pendingApplyAmount }} · 结算单 {{ p.billCount }} 张 / {{ p.billAmount }}
            · 本期付款 {{ p.paidInPeriod }} · 本期付清归集 {{ p.paidOffAmount }}
            · 期末未付余额 {{ p.billUnpaidBalance }}
          </div>
          <div
            v-if="!(summary?.byPayerEntity ?? []).length"
            class="text-ink-3"
          >
            无打款主体数据
          </div>
        </div>
      </div>
    </Drawer>
  </div>
</template>
