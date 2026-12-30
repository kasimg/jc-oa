<script setup lang="ts">
// 历史计价台账 /pricinghistory (operating-accounts ticket 06) — 只读追溯页:
// 客户侧(询报价/承接报价/客户结算)与执行侧(执行计价明细/供应商参考价/执行结算/调价)自动沉淀记录;
// 支持项目/交易方/时间/数据类型/单位/计价条件/侧别/记录类型筛选与来源追溯; 导出按写点显示.
// 权限、项目范围、字段脱敏全由服务端裁好 (hiddenColumns 隐列, 客户侧单价/金额/客户全称整键不发).
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Download, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import Drawer from '@/components/Drawer.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { tableFilterPayload } from '@/biz/tableFilter'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { PT } from '@/permPoints'
import {
  PRICING_HISTORY_HIDDEN, PRICING_HISTORY_ROWS,
  exportPricingHistoryXlsx, loadPricingHistory, pricingHistoryConditionsText,
  pricingHistoryMissingText, pricingHistoryPriceText, type PricingHistoryQuery, type PricingHistoryRow,
} from '@/data/pricingHistory'

const auth = useAuthStore()
const router = useRouter()
const canExport = computed(() => auth.hasPoint(PT['pricingHistory.export']))
const keyword = ref('')
const range = reactive({ from: '', to: '' })
const page = shallowRef(1)
const pageSize = shallowRef(20)
const detailOpen = ref(false)
const detailRow = shallowRef<PricingHistoryRow | null>(null)

const hidden = computed(() => new Set(PRICING_HISTORY_HIDDEN.list))

const baseCols: OaCol<PricingHistoryRow>[] = [
  { key: 'bizDate', title: '业务时间', width: 'w-[104px]', filterType: 'date', filterValue: (r) => r.bizDate || '', text: (r) => r.bizDate || '—' },
  { key: 'sideText', title: '侧别', width: 'w-[76px]', type: 'badge', filterType: 'enum', filterValue: (r) => r.sideText || r.side || '', text: (r) => r.sideText || r.side },
  { key: 'entryKindText', title: '记录类型', width: 'w-[116px]', filterType: 'enum', filterValue: (r) => r.entryKindText || r.entryKind || '', text: (r) => r.entryKindText || r.entryKind },
  { key: 'projectCode', title: '项目', width: 'w-[170px]', strong: true, filterType: 'enum', filterValue: (r) => r.projectCode || '', text: (r) => r.projectCode || '—', tip: (r) => r.projectName },
  { key: 'customerName', title: '客户', width: 'w-[150px]', filterType: 'enum', filterValue: (r) => r.customerName || r.counterpartyName || '', text: (r) => r.customerName || r.counterpartyName || '—' },
  { key: 'supplierName', title: '供应商', width: 'w-[150px]', filterType: 'enum', filterValue: (r) => r.supplierName || '', text: (r) => r.supplierName || '—' },
  { key: 'baseName', title: '基地', width: 'w-[140px]', filterType: 'enum', filterValue: (r) => r.baseName || '', text: (r) => r.baseName || '—' },
  { key: 'stage', title: '环节', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => r.stage || '', text: (r) => r.stage || '—' },
  { key: 'dataType', title: '数据类型', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => r.dataType || '', text: (r) => r.dataType || '—' },
  { key: 'unit', title: '单位', width: 'w-[70px]', filterType: 'enum', filterValue: (r) => r.unit || '', text: (r) => r.unit || '—' },
  { key: 'queue', title: '队列', width: 'w-[78px]', filterType: 'enum', filterValue: (r) => r.queue || '', text: (r) => r.queue || '—' },
  { key: 'arPrice', title: '客户侧单价', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => r.arPrice || '', sortValue: (r) => r.arPrice || '', text: (r) => pricingHistoryPriceText(r, 'arPrice') },
  { key: 'estQty', title: '预估量', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.estQty || '', sortValue: (r) => r.estQty || '', text: (r) => r.estQty || '—' },
  { key: 'customerAmount', title: '客户侧金额', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => r.customerAmount || '', sortValue: (r) => r.customerAmount || '', text: (r) => r.customerAmount || '—' },
  { key: 'execRefPrice', title: '执行参考价', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => r.execRefPrice || '', sortValue: (r) => r.execRefPrice || '', text: (r) => pricingHistoryPriceText(r, 'execRefPrice') },
  { key: 'execSettlePrice', title: '执行结算单价', width: 'w-[120px]', num: true, filterType: 'num', filterValue: (r) => r.execSettlePrice || '', sortValue: (r) => r.execSettlePrice || '', text: (r) => r.execSettlePrice || '—' },
  { key: 'qty', title: '完成量', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.qty || '', sortValue: (r) => r.qty || '', text: (r) => r.qty || '—' },
  { key: 'coef', title: '系数', width: 'w-[70px]', num: true, filterType: 'num', filterValue: (r) => r.coef, sortValue: (r) => r.coef, text: (r) => r.coef == null ? '—' : String(r.coef) },
  { key: 'bonus', title: '奖惩', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.bonus || '', sortValue: (r) => r.bonus || '', text: (r) => r.bonus || '—' },
  { key: 'finalAmount', title: '最终金额', width: 'w-[100px]', num: true, strong: true, filterType: 'num', filterValue: (r) => r.finalAmount || '', sortValue: (r) => r.finalAmount || '', text: (r) => r.finalAmount || '—' },
  { key: 'priceBefore', title: '原价', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.priceBefore || '', sortValue: (r) => r.priceBefore || '', text: (r) => pricingHistoryPriceText(r, 'priceBefore') },
  { key: 'priceAfter', title: '新价', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.priceAfter || '', sortValue: (r) => r.priceAfter || '', text: (r) => pricingHistoryPriceText(r, 'priceAfter') },
  { key: 'effectiveAt', title: '调价时间', width: 'w-[150px]', filterType: 'date', filterValue: (r) => r.effectiveAt || r.bizDate || '', text: (r) => r.effectiveAt || r.bizDate || '—' },
  { key: 'operatorName', title: '经办人', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => r.operatorName || '', text: (r) => r.operatorName || '—' },
  { key: 'changeReason', title: '变更原因', width: 'w-[160px]', tdClass: 'max-w-[180px] truncate', filterType: 'text', filterValue: (r) => r.changeReason || '', tip: (r) => r.changeReason, text: (r) => r.changeReason || '—' },
  { key: 'bizDateRaw', title: '原始备注', width: 'w-[160px]', filterType: 'text', filterValue: (r) => r.rawNote || '', text: (r) => r.rawNote || '—', tip: (r) => r.rawNote },
  { key: 'sourceDocCode', title: '来源单据', width: 'w-[140px]', filterType: 'text', filterValue: (r) => (r.sourceDocKindText ? `${r.sourceDocKindText} ${r.sourceDocCode}` : r.sourceDocCode) || '', text: (r) => r.sourceDocKindText ? `${r.sourceDocKindText} ${r.sourceDocCode}` : r.sourceDocCode },
  { key: 'op', title: '操作', width: 'w-[60px]', type: 'actions', acts: (): OaRowAct[] => [{ k: 'view', t: '查看', icon: 'eye' }] },
]

const columns = computed(() => baseCols.filter((c) => !hidden.value.has(c.key)))

const baseList = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return [...PRICING_HISTORY_ROWS]
  const hid = hidden.value
  return PRICING_HISTORY_ROWS.filter((r) => {
    const fields = [
      r.projectCode, r.projectName, r.supplierName, r.baseName, r.stage, r.dataType,
      r.unit, r.queue, r.operatorName, r.changeReason, r.rawNote, r.sourceDocCode,
      r.entryKindText, r.sideText,
      ...(hid.has('customerName') ? [] : [r.customerName, r.counterpartyName]),
    ]
    return fields.some((v) => v.toLowerCase().includes(q))
  })
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseList.value, () => columns.value, {
  topFilterKey: () => [keyword.value, range.from, range.to],
})

// 字段 ACL 隐藏列不可保留遗留筛选或排序
watch(hidden, (hid) => {
  if (sort.value.key && hid.has(sort.value.key)) sort.value = { key: '', dir: '' }
  const next = { ...colFilters.value }
  let changed = false
  for (const k of Object.keys(next)) {
    if (hid.has(k)) { delete next[k]; changed = true }
  }
  if (changed) colFilters.value = next
})

const hasFilterRail = useFilterRail(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜项目 / 客户 / 供应商 / 基地 / 类型 / 备注…',
  onUpdateSearch: (val: string) => { keyword.value = val; page.value = 1 },
  cols: columns.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['sideText', 'entryKindText', 'projectCode', 'customerName', 'supplierName'],
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: () => {
    resetAllFilters()
    page.value = 1
  },
}))

useTopbarActions(() => {
  const items: TopbarActionItem[] = [
    { id: 'pricing-history-refresh', label: '刷新', icon: RefreshCw, onClick: () => void reload() },
  ]
  if (canExport.value) {
    items.push({ id: 'pricing-history-export', label: '导出', icon: Download, primary: true, onClick: () => void exportFiltered() })
  }
  return items
})

async function reload(): Promise<void> {
  await loadPricingHistory({ from: range.from, to: range.to })
}

watch(() => [range.from, range.to], () => {
  void reload()
})

function resetAllFilters(): void {
  const hadRange = Boolean(range.from || range.to)
  range.from = ''
  range.to = ''
  keyword.value = ''
  clearColFilters()
  if (!hadRange) void reload()
}

function buildExportQuery(): Partial<PricingHistoryQuery> & { colFilters?: string; sortKey?: string; sortDir?: string } {
  return {
    from: range.from,
    to: range.to,
    ...tableFilterPayload(colFilters.value, sort.value),
  }
}

async function exportFiltered(): Promise<void> {
  try {
    const name = await exportPricingHistoryXlsx(buildExportQuery())
    toast(`已导出 ${name}`)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

function openDetail(row: PricingHistoryRow): void {
  detailRow.value = row
  detailOpen.value = true
}

function onRowClick(row: PricingHistoryRow): void {
  openDetail(row)
}

function onAct(row: PricingHistoryRow, key: string): void {
  if (key === 'view') openDetail(row)
}

function sourceRoute(row: PricingHistoryRow): string | null {
  if (row.sourceDocKind === 'project_pricing' && row.projectCode) return `/project/${row.projectCode}`
  if (row.sourceDocKind === 'inquiry_quote') return '/inquiry'
  if (row.sourceDocKind === 'customer_settlement' || row.sourceDocKind === 'settle_apply') return '/settle'
  return row.projectCode ? `/project/${row.projectCode}` : null
}

function traceSource(row: PricingHistoryRow): void {
  const path = sourceRoute(row)
  if (path) void router.push(path)
}

function jsonText(value: Record<string, unknown> | null): string {
  return value ? JSON.stringify(value, null, 2) : '—'
}

function stageSummary(row: PricingHistoryRow): string {
  return [row.stage, row.dataType, row.unit, row.queue].filter(Boolean).join(' / ') || '—'
}

useKeepAliveRefresh(() => void reload())
</script>

<template>
  <div class="page-bounded">
    <div>
      <PageHeader
        v-if="!hasFilterRail"
        title="历史计价台账"
      >
        <button
          class="btn ghost"
          type="button"
          @click="reload"
        >
          <RefreshCw class="mr-1 h-3.5 w-3.5" />刷新
        </button>
        <button
          v-if="canExport"
          class="btn primary"
          type="button"
          @click="exportFiltered"
        >
          <Download class="mr-1 h-3.5 w-3.5" />导出
        </button>
      </PageHeader>
      <DataLoadBanner
        tag="pricingHistory"
        :retry="() => void reload()"
      />
      <div
        v-if="hasFilterRail"
        class="mb-2 flex items-center gap-1.5"
      >
        <span class="text-[12px] text-ink-3">业务时间</span>
        <OaDateField
          v-model="range.from"
          class="inp h-8 iw-m"
          placeholder="开始日期"
        />
        <span class="text-ink-3">~</span>
        <OaDateField
          v-model="range.to"
          class="inp h-8 iw-m"
          placeholder="结束日期"
        />
      </div>
    </div>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜项目 / 客户 / 供应商 / 基地 / 类型 / 备注…"
      :cols="columns"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :has-extra-active="Boolean(range.from || range.to)"
      :row-key="(r: PricingHistoryRow) => r.id"
      :row-click="onRowClick"
      min-width="min-w-[2100px]"
      empty-text="暂无历史计价记录"
      @reset="resetAllFilters"
      @act="onAct"
    >
      <template
        v-if="!hasFilterRail"
        #top-left
      >
        <div class="flex items-center gap-1.5">
          <OaDateField
            v-model="range.from"
            class="inp h-9 iw-m"
            placeholder="开始日期"
          />
          <span class="text-ink-3">~</span>
          <OaDateField
            v-model="range.to"
            class="inp h-9 iw-m"
            placeholder="结束日期"
          />
        </div>
      </template>
    </ListPane>

    <Drawer
      v-model:open="detailOpen"
      title="历史计价记录"
      size="md"
    >
      <div
        v-if="detailRow"
        class="space-y-4 text-[13px]"
      >
        <div class="grid grid-cols-2 gap-x-6 gap-y-2">
          <div><span class="text-ink-3">侧别：</span>{{ detailRow.sideText || detailRow.side }}</div>
          <div><span class="text-ink-3">记录类型：</span>{{ detailRow.entryKindText || detailRow.entryKind }}</div>
          <div><span class="text-ink-3">业务时间：</span>{{ detailRow.bizDate || '—' }}</div>
          <div><span class="text-ink-3">适用期间：</span>{{ detailRow.applicableFrom || '—' }} ~ {{ detailRow.applicableTo || '—' }}</div>
          <div><span class="text-ink-3">项目：</span>{{ detailRow.projectCode || '—' }} {{ detailRow.projectName }}</div>
          <div><span class="text-ink-3">客户 / 供应商 / 基地：</span>{{ detailRow.customerName || '—' }} / {{ detailRow.supplierName || '—' }} / {{ detailRow.baseName || '—' }}</div>
          <div><span class="text-ink-3">负责人 / PM：</span>{{ detailRow.owner || '—' }} / {{ detailRow.pm || '—' }}</div>
          <div>
            <span class="text-ink-3">环节 / 类型 / 单位 / 队列：</span>{{ stageSummary(detailRow) }}
          </div>
          <div><span class="text-ink-3">客户侧单价 / 预估量：</span>{{ pricingHistoryPriceText(detailRow, 'arPrice') }} / {{ detailRow.estQty || '—' }}</div>
          <div><span class="text-ink-3">客户侧金额：</span>{{ detailRow.customerAmount || '—' }}</div>
          <div><span class="text-ink-3">执行参考价 / 执行结算单价：</span>{{ pricingHistoryPriceText(detailRow, 'execRefPrice') }} / {{ detailRow.execSettlePrice || '—' }}</div>
          <div><span class="text-ink-3">完成量 / 系数 / 奖惩：</span>{{ detailRow.qty || '—' }} / {{ detailRow.coef ?? '—' }} / {{ detailRow.bonus || '—' }}</div>
          <div><span class="text-ink-3">最终金额：</span>{{ detailRow.finalAmount || '—' }}</div>
          <div><span class="text-ink-3">人工覆盖：</span>{{ detailRow.manualOverride ? '是' : '否' }}</div>
          <div><span class="text-ink-3">取价依据：</span>{{ detailRow.priceBasis || '—' }}</div>
          <div><span class="text-ink-3">调价：</span>{{ detailRow.priceField || '—' }} {{ pricingHistoryPriceText(detailRow, 'priceBefore') }} → {{ pricingHistoryPriceText(detailRow, 'priceAfter') }}</div>
          <div><span class="text-ink-3">调价时间 / 经办人：</span>{{ detailRow.effectiveAt || detailRow.bizDate || '—' }} / {{ detailRow.operatorName || '—' }}</div>
          <div><span class="text-ink-3">变更原因：</span>{{ detailRow.changeReason || '—' }}</div>
          <div class="col-span-2">
            <span class="text-ink-3">计价条件：</span>{{ pricingHistoryConditionsText(detailRow) || '—' }}
          </div>
          <div class="col-span-2">
            <span class="text-ink-3">原始备注：</span>{{ detailRow.rawNote || '—' }}
          </div>
          <div class="col-span-2">
            <span class="text-ink-3">缺失标记：</span>{{ pricingHistoryMissingText(detailRow) || '无' }}
          </div>
          <div class="col-span-2">
            <span class="text-ink-3">来源单据：</span>{{ detailRow.sourceDocKindText || detailRow.sourceDocKind }} {{ detailRow.sourceDocCode }} #{{ detailRow.sourceDocId }} (v{{ detailRow.sourceVersion }}, {{ detailRow.sourceLineRef }})
          </div>
        </div>
        <div v-if="sourceRoute(detailRow)">
          <button
            class="btn ghost"
            type="button"
            @click="traceSource(detailRow)"
          >
            追溯原单
          </button>
        </div>
        <div>
          <div class="mb-1 font-semibold text-ink-2">
            计算依据
          </div>
          <pre class="max-h-48 overflow-auto rounded bg-panel-2 p-3 text-[12px]">{{ jsonText(detailRow.calcBasis) }}</pre>
        </div>
        <div>
          <div class="mb-1 font-semibold text-ink-2">
            原始快照
          </div>
          <pre class="max-h-64 overflow-auto rounded bg-panel-2 p-3 text-[12px]">{{ jsonText(detailRow.snapshot) }}</pre>
        </div>
      </div>
    </Drawer>
  </div>
</template>
