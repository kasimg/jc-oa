<script setup lang="ts">
// 跨月对账异常与待办中心 /reconcileexceptions (reconcile ticket 10) — 只读列表 + 详情抽屉:
// 待办与异常分开, 独立于月份筛选 (查询月仅作上下文, 历史未处理事项与处理记录跨月可找回);
// 逐票差异可填写说明/财务确认并查看确认快照, 详情附历史处理记录与统一业务时间线跳转.
// 权限点/数据范围/字段脱敏全由服务端裁好; 页面按 auth.hasPoint 显露写动作, 按 hiddenColumns 口径收敛展示.
import { computed, reactive, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'
import {
  CheckCircle2, History, MessageSquareText, RefreshCw,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import Drawer from '@/components/Drawer.vue'
import ArDiffExplainModal from '@/components/ArDiffExplainModal.vue'
import ArDiffConfirmModal from '@/components/ArDiffConfirmModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { reconCheckClass, reconProgressClass, reconProgressText } from '@/biz/reconcile'
import {
  EXCEPTION_CATEGORY_CODES, exceptionAmountItems, exceptionAmountLabel, exceptionAmountText,
  exceptionAmountValue, exceptionCanAct, exceptionAsDiff, exceptionCategoryText,
  exceptionCheckTone, exceptionEventRoute, exceptionInvoiceLink, exceptionKindClass,
  exceptionKindText, exceptionKindTone, exceptionPartyText, exceptionProgressTone,
  exceptionProjectFullText, exceptionProjectText, exceptionResultText, exceptionTimelineLink,
  exceptionTimeText,
} from '@/biz/reconcileExceptions'
import {
  timelineDocText, timelineSnapshotAmountViews, timelineValueText,
} from '@/biz/bizTimeline'
import {
  EMPTY_RECONCILE_EXCEPTION_FILTERS, RECONCILE_EXCEPTION_DETAIL, RECONCILE_EXCEPTION_HIDDEN,
  RECONCILE_EXCEPTION_ROWS, loadReconcileExceptionDetail, loadReconcileExceptions,
  type ReconcileException, type ReconcileExceptionFilters,
} from '@/data/reconcileExceptions'
import type { ReconInvoiceDiff } from '@/data/reconDiff'
import { BOOT_ERRORS } from '@/data/helpers'
import { moneyText } from '@/utils/format'

const auth = useAuthStore()
const filters = reactive<ReconcileExceptionFilters>({ ...EMPTY_RECONCILE_EXCEPTION_FILTERS })
const kw = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const detailOpen = ref(false)
const activeKey = ref('')
const explainOpen = ref(false)
const confirmOpen = ref(false)

/** 当前筛选重拉; 详情抽屉打开时同步刷新单行 (含历史事件/快照/时间线) */
async function reloadExceptions(): Promise<void> {
  await loadReconcileExceptions({ ...filters })
  if (detailOpen.value && activeKey.value) {
    await loadReconcileExceptionDetail(activeKey.value, { ...filters })
  }
}

function applyFilter(): void {
  page.value = 1
  void reloadExceptions()
}

function toggleOnlyOpen(): void {
  filters.onlyOpen = filters.onlyOpen === 'true' ? '' : 'true'
  applyFilter()
}

function resetFilter(): void {
  Object.assign(filters, EMPTY_RECONCILE_EXCEPTION_FILTERS)
  kw.value = ''
  clearColFilters()
  page.value = 1
  void reloadExceptions()
}

// KeepAlive 露面真重拉 (含首挂): 按当前筛选重发 GET /api/reconcileExceptions
useKeepAliveRefresh(() => void reloadExceptions())

const baseColumns: OaCol<ReconcileException>[] = [
  {
    key: 'kind', title: '类型', width: 'w-[64px]', type: 'badge', filterType: 'enum',
    text: (r) => exceptionKindText(r), tone: (r) => exceptionKindTone(r.kind),
  },
  {
    key: 'categoryText', title: '分类', width: 'w-[170px]', filterType: 'enum',
    text: (r) => exceptionCategoryText(r),
  },
  {
    key: 'proj', title: '项目', width: 'w-[190px]', filterType: 'enum', tdClass: 'max-w-[190px] truncate',
    text: (r) => exceptionProjectFullText(r), tip: (r) => exceptionProjectFullText(r),
    filterValue: (r) => exceptionProjectFullText(r),
  },
  {
    key: 'docNo', title: '单据编号', width: 'w-[140px]', strong: true, filterType: 'text',
    text: (r) => r.docNo || '—', filterValue: (r) => r.docNo || '',
  },
  {
    key: 'party', title: '往来方', width: 'w-[150px]', filterType: 'enum', tdClass: 'max-w-[150px] truncate',
    text: (r) => exceptionPartyText(r), tip: (r) => exceptionPartyText(r),
  },
  {
    key: 'time', title: '归属月 / 约定回款', width: 'w-[225px]', filterType: 'month',
    text: (r) => exceptionTimeText(r),
    filterValue: (r) => r.month || '',
    sortValue: (r) => r.month || r.dueDate || '',
  },
  {
    key: 'amount', title: '金额', width: 'w-[190px]', num: true, filterType: 'num',
    text: (r) => `${exceptionAmountLabel(r)} ${exceptionAmountText(r)}`,
    filterValue: (r) => exceptionAmountValue(r),
    sortValue: (r) => exceptionAmountValue(r),
  },
  {
    key: 'checkStatus', title: '核对状态', width: 'w-[100px]', type: 'badge', filterType: 'enum',
    text: (r) => r.checkStatus || '—', tone: (r) => exceptionCheckTone(r.checkStatus),
    filterValue: (r) => r.checkStatus || '',
  },
  {
    key: 'progressStatus', title: '处理进度', width: 'w-[100px]', type: 'badge', filterType: 'enum',
    text: (r) => r.progressStatus || '—', tone: (r) => exceptionProgressTone(r.progressStatus),
    filterValue: (r) => r.progressStatus || '',
  },
  {
    key: 'result', title: '处理说明 / 确认', width: 'w-[190px]', filterType: 'text', tdClass: 'max-w-[190px] truncate',
    text: (r) => exceptionResultText(r), tip: (r) => exceptionResultText(r),
    filterValue: (r) => exceptionResultText(r),
  },
  {
    key: 'acts', title: '操作', type: 'actions', width: 'w-[64px]',
    acts: () => [{ k: 'view', t: '查看', icon: 'eye' }],
  },
]

const columns = computed(() => baseColumns.filter((c) => !RECONCILE_EXCEPTION_HIDDEN.list.includes(c.key)))

const baseRows = computed(() => {
  let rows = [...RECONCILE_EXCEPTION_ROWS]
  if (filters.onlyOpen === 'true') rows = rows.filter((r) => r.open)
  const q = kw.value.trim().toLowerCase()
  if (q) {
    rows = rows.filter((r) =>
      [exceptionProjectFullText(r), r.docNo, exceptionPartyText(r), exceptionCategoryText(r), exceptionResultText(r)]
        .some((s) => s.toLowerCase().includes(q)))
  }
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
} = useTableHeaderFilter(() => baseRows.value, () => columns.value, {
  topFilterKey: () => [kw.value, filters.month, filters.onlyOpen, RECONCILE_EXCEPTION_ROWS.length],
})

const detail = computed(() => RECONCILE_EXCEPTION_DETAIL.value)
const detailDiff = computed<ReconInvoiceDiff | null>(() => (
  detail.value ? exceptionAsDiff(detail.value) : null
))
const detailAmounts = computed(() => (detail.value ? exceptionAmountItems(detail.value) : []))
const detailEvents = computed(() => detail.value?.events ?? [])
const detailSnapshots = computed(() => detail.value?.snapshots ?? [])
const detailTimeline = computed(() => detail.value?.timeline ?? [])
const detailLink = computed(() => (detail.value ? exceptionTimelineLink(detail.value) : '/timeline'))
const invoiceLink = computed(() => (
  detail.value?.category === EXCEPTION_CATEGORY_CODES.receiptDiff
    ? exceptionInvoiceLink(detail.value) : ''))
const detailActive = computed(() => (detail.value ? exceptionCanAct(detail.value) : false))
const canExplain = computed(() => auth.hasPoint(PT['reconcile.explain']))
const canConfirm = computed(() => auth.hasPoint(PT['reconcile.confirm']))

function openDetail(row: ReconcileException): void {
  activeKey.value = row.key
  detailOpen.value = true
  RECONCILE_EXCEPTION_DETAIL.value = null
  void loadReconcileExceptionDetail(row.key, { ...filters })
}

function reloadDetail(): void {
  if (!activeKey.value) return
  void loadReconcileExceptionDetail(activeKey.value, { ...filters })
}

function onAct(row: ReconcileException, key: string): void {
  if (key === 'view') openDetail(row)
}

function onDiffDone(): void {
  void reloadExceptions()
}

function closeDetail(): void {
  detailOpen.value = false
  explainOpen.value = false
  confirmOpen.value = false
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: () => { void reloadExceptions() },
  },
]))

useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜索项目 / 单号 / 往来方 / 分类…',
  onUpdateSearch: (v) => { kw.value = v },
  cols: columns.value,
  priorityCols: ['kind', 'categoryText', 'checkStatus', 'progressStatus', 'proj', 'party', 'time', 'amount'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilter,
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="对账异常中心" />

    <DataLoadBanner
      tag="reconcileExceptions"
      :retry="() => void reloadExceptions()"
    />

    <div class="mb-2 flex flex-wrap items-center gap-2">
      <input
        v-model="filters.month"
        class="inp h-8 w-[140px]"
        placeholder="查询月 YYYY-MM"
        @keydown.enter="applyFilter"
      >
      <button
        type="button"
        class="btn h-8"
        @click="applyFilter"
      >
        查询
      </button>
      <button
        type="button"
        class="tag-chip cursor-pointer font-semibold transition-colors"
        :class="filters.onlyOpen === 'true' ? 'border-accent bg-accent-soft text-accent' : 'hover:border-line-2'"
        @click="toggleOnlyOpen"
      >
        仅看未关闭
      </button>
      <span class="text-[11.5px] text-ink-3">查询月仅作上下文，历史未处理事项不受月份限制</span>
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
      search-placeholder="搜索项目 / 单号 / 往来方 / 分类…"
      :has-extra-active="Boolean(filters.month.trim() || filters.onlyOpen === 'true')"
      :cols="columns"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: ReconcileException) => r.key"
      :row-click="openDetail"
      min-width="min-w-[1640px]"
      empty-text="暂无对账异常或待办事项"
      @reset="resetFilter"
      @act="onAct"
    />

    <Drawer
      v-if="detailOpen"
      :open="true"
      :title="detail ? `${exceptionCategoryText(detail)} · ${detail.docNo || detail.key}` : '对账异常详情'"
      size="lg"
      module="finance"
      @close="closeDetail"
    >
      <template #subtitle>
        项目 {{ detail ? exceptionProjectFullText(detail) : '—' }} · {{ detail ? exceptionKindText(detail) : '—' }}
      </template>

      <div class="space-y-4">
        <div
          v-if="BOOT_ERRORS.reconcileExceptionDetail"
          class="rounded-[10px] border border-line px-4 py-3 text-[13px] text-warn"
        >
          {{ BOOT_ERRORS.reconcileExceptionDetail }}
          <button
            class="btn ml-2"
            type="button"
            @click="reloadDetail"
          >
            重试
          </button>
        </div>
        <div
          v-else-if="!detail"
          class="text-[13px] text-ink-3"
        >
          加载中…
        </div>

        <template v-if="detail">
          <div class="flex flex-wrap items-center gap-2">
            <span
              class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
              :class="exceptionKindClass(detail.kind)"
            >{{ exceptionKindText(detail) }}</span>
            <span class="text-[13px] font-semibold text-ink">{{ exceptionCategoryText(detail) }}</span>
            <span
              v-if="detail.checkStatus"
              class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
              :class="reconCheckClass(detail.checkStatus)"
            >{{ detail.checkStatus }}</span>
            <span
              v-if="detail.progressStatus"
              class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
              :class="reconProgressClass(detail.progressStatus)"
            >{{ reconProgressText(detail.progressStatus) }}</span>
            <span
              v-if="detail.basisVersion != null"
              class="text-[12px] text-ink-3"
            >核对依据 v{{ detail.basisVersion }}</span>
          </div>

          <div class="flex flex-wrap items-center gap-2">
            <RouterLink
              :to="detailLink"
              class="btn"
            >
              <History class="h-3.5 w-3.5" /> 查看统一业务时间线
            </RouterLink>
            <RouterLink
              v-if="invoiceLink"
              :to="invoiceLink"
              class="btn"
            >
              查看原发票详情
            </RouterLink>
            <button
              v-if="detailActive && canExplain"
              class="btn"
              type="button"
              @click="explainOpen = true"
            >
              <MessageSquareText class="h-3.5 w-3.5" /> 填写差异说明
            </button>
            <button
              v-if="detailActive && canConfirm"
              class="btn primary"
              type="button"
              @click="confirmOpen = true"
            >
              <CheckCircle2 class="h-3.5 w-3.5" /> 财务确认
            </button>
          </div>

          <div class="rounded-[10px] border border-line p-4">
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              事项信息
            </div>
            <div class="grid grid-cols-2 gap-x-4 gap-y-1.5 text-[13px] text-ink-2">
              <div>项目：{{ exceptionProjectFullText(detail) }}</div>
              <div>往来方：{{ exceptionPartyText(detail) }}</div>
              <div>单据：{{ detail.docNo || detail.key }}（{{ detail.refType || '—' }}）</div>
              <div>归属月 / 期间：{{ detail.month || '—' }} / {{ detail.period || '—' }}</div>
              <div>
                约定回款日：{{ detail.dueDate || '—' }}
                <span v-if="detail.overdueDays !== null && detail.overdueDays > 0">（逾期 {{ detail.overdueDays }} 天）</span>
              </div>
              <div>项目编号：{{ exceptionProjectText(detail) }}</div>
              <div v-if="detail.supplierName">
                供应商：{{ detail.supplierName }}
              </div>
              <div v-if="detail.payerName">
                打款主体：{{ detail.payerName }}
              </div>
              <div>事项状态：{{ detail.open ? '未关闭' : '已关闭' }}</div>
            </div>
          </div>

          <div
            v-if="detailAmounts.length"
            class="rounded-[10px] border border-line p-4"
          >
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              金额与差额
            </div>
            <div class="grid grid-cols-3 gap-x-4 gap-y-1.5 text-[13px] text-ink-2">
              <div
                v-for="a in detailAmounts"
                :key="a.key"
              >
                <span class="text-ink-3">{{ a.label }}：</span>{{ a.value }}<span
                  v-if="a.misc"
                  class="ml-1 text-ink-3"
                >{{ a.misc }}</span>
              </div>
            </div>
          </div>

          <div
            v-if="detail.explanation || detail.explainedBy || detail.explainedAt"
            class="rounded-[8px] border border-line bg-canvas px-3 py-2 text-[13px]"
          >
            <div class="font-semibold text-ink">
              差异说明
            </div>
            <div class="text-[11.5px] text-ink-3">
              {{ detail.explainedBy || '—' }} {{ detail.explainedAt || '' }}
            </div>
            <div class="mt-1 whitespace-pre-wrap text-ink-2">
              {{ detail.explanation || '—' }}
            </div>
          </div>

          <div
            v-if="detail.confirmedBy || detail.confirmedAt || detail.confirmedReason || detail.confirmedConclusion || detail.confirmedDiff"
            class="rounded-[8px] border border-line bg-canvas px-3 py-2 text-[13px]"
          >
            <div class="font-semibold text-ink">
              财务确认
            </div>
            <div class="mt-1 text-ink-2">
              {{ detail.confirmedBy || '—' }} {{ detail.confirmedAt || '' }} · 确认结论 {{ detail.confirmedConclusion || '—' }}
            </div>
            <div class="mt-0.5 text-ink-2">
              确认原因：{{ detail.confirmedReason || '—' }}
              <span class="ml-2 text-ink-3">确认差额 {{ detail.confirmedDiff ? moneyText(detail.confirmedDiff) : '—' }}</span>
            </div>
          </div>

          <div
            v-for="(snap, si) in detailSnapshots"
            :key="snap.trailId || si"
            class="rounded-[8px] border border-line bg-canvas px-3 py-2.5 text-[13px]"
          >
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="font-semibold text-ink">
                确认快照 #{{ detailSnapshots.length - si }}
              </div>
              <div class="text-[11.5px] text-ink-3">
                {{ snap.confirmedBy || '—' }} · {{ snap.confirmedAt || '—' }} · 规则 {{ snap.ruleVersion || '—' }}
              </div>
            </div>
            <div class="mt-1.5 text-ink-2">
              确认原因：{{ snap.reason || '—' }}；结论：{{ snap.conclusion || '—' }}；确认差额：{{ snap.diff ? moneyText(snap.diff) : '—' }}
            </div>
            <div
              v-if="snap.documents.length"
              class="mt-1.5"
            >
              <div class="text-[11.5px] font-semibold text-ink-3">
                原单据与版本
              </div>
              <div
                v-for="(d, di) in snap.documents"
                :key="`${d.docType}-${d.docId}-${di}`"
                class="text-ink-2"
              >
                {{ timelineDocText(d) }}
              </div>
            </div>
            <div
              v-if="snap.amounts.length"
              class="mt-1.5"
            >
              <div class="text-[11.5px] font-semibold text-ink-3">
                快照金额项
              </div>
              <div class="grid grid-cols-3 gap-x-3 gap-y-1">
                <div
                  v-for="a in timelineSnapshotAmountViews(snap.amounts)"
                  :key="a.key"
                >
                  <span class="text-ink-3">{{ a.label }}：</span>{{ a.value }}
                </div>
              </div>
            </div>
            <div
              v-if="snap.basis !== null"
              class="mt-1.5"
            >
              <div class="text-[11.5px] font-semibold text-ink-3">
                计算依据
              </div>
              <pre class="whitespace-pre-wrap break-all rounded-[8px] bg-panel-2 p-3 text-[12px] leading-[1.6] text-ink-2">{{ timelineValueText(snap.basis) }}</pre>
            </div>
          </div>

          <div
            v-if="detailEvents.length"
            class="rounded-[8px] border border-line bg-canvas px-3 py-2 text-[13px]"
          >
            <div class="font-semibold text-ink">
              处理记录
            </div>
            <div
              v-for="ev in detailEvents"
              :key="ev.id"
              class="mt-1.5 border-t border-line/60 pt-1.5 text-ink-2 first:border-t-0 first:pt-0"
            >
              <div>
                <span class="text-ink-3">{{ ev.at }} {{ ev.actorName || '系统' }}</span>
                · {{ ev.eventText || ev.eventType }}
                <span
                  v-if="exceptionEventRoute(ev)"
                  class="ml-1 text-ink-3"
                >{{ exceptionEventRoute(ev) }}</span>
                <span
                  v-if="ev.basisVersion != null"
                  class="ml-1 text-ink-3"
                >依据 v{{ ev.basisVersion }}</span>
              </div>
              <div
                v-if="ev.note"
                class="mt-0.5 text-ink-3"
              >
                {{ ev.note }}
              </div>
            </div>
          </div>

          <div class="rounded-[10px] border border-line p-4">
            <div class="mb-2 flex items-center justify-between gap-2">
              <span class="text-[12px] font-bold text-ink-3">统一业务时间线（{{ detailTimeline.length }}）</span>
              <RouterLink
                :to="detailLink"
                class="btn sm"
              >
                查看完整时间线
              </RouterLink>
            </div>
            <div
              v-if="detailTimeline.length"
              class="space-y-1.5 text-[12.5px] text-ink-2"
            >
              <div
                v-for="t in detailTimeline"
                :key="t.id"
              >
                <span class="text-ink-3">{{ t.operatedAt }}</span>
                · {{ t.kindText || t.kind }}
                · {{ t.docTypeText || t.docType }} {{ t.docCode || t.docId }}
                · {{ t.actionText || t.action }}
                <span v-if="t.reason">· {{ t.reason }}</span>
                <span class="text-ink-3">{{ t.actorName }}</span>
              </div>
            </div>
            <div
              v-else
              class="text-[12.5px] text-ink-3"
            >
              暂无统一业务时间线记录
            </div>
          </div>
        </template>
      </div>
    </Drawer>

    <ArDiffExplainModal
      v-model:open="explainOpen"
      :diff="detailDiff"
      @done="onDiffDone"
    />
    <ArDiffConfirmModal
      v-model:open="confirmOpen"
      :diff="detailDiff"
      @done="onDiffDone"
      @stale="reloadDetail"
    />
  </div>
</template>
