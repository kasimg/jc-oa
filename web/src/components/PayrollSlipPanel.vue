<script setup lang="ts">
// 电子工资条面板 (薪酬菜单重组 刀3 切片2): 承接原 /payslip 页三块内容 —— 「发放记录」「反馈记录」
// 「发放统计」, script 逻辑整体搬移零行为改动 (契约照 server com.jc.oa.payroll):
//   发放记录 吃 GET /api/payroll/slip-batches 分页 + 建批 (从该月已确认单拷快照) + 发送
//   (站内信逐员工, 回送达数) + 删除 (未发送可删) + 批详情抽屉 (批行 + 确认统计);
//   反馈记录 吃 GET /api/payroll/slip-feedbacks 台账 (员工/年度/处理态过滤) + 标记已处理;
//   发放统计 吃 GET /api/payroll/slip-stats 年度逐月计数 (口径 = 已发送批)。
// 三块共用页签行已收归父层 views/payroll/index.vue (data/payrollNav 的 slip 组): 本件只吃 active
// 渲染对应块, 不自持签行、不碰地址栏。露面重拉走父层面板通用口径 —— 父层翻 panelEpoch 让本件
// 随 :key 重挂, onMounted 按生效签现拉 (与 PayrollMonthlyPanel/PayrollPayPanel 同款), 故本件不接
// useKeepAliveRefresh (那是页面级 hook, 挂在本件上会与父层回调重复且取错滚动归属)。
// 写动作全走 submitWithToast, data 层只抛异常 (SAL-1086~1092 原句上屏); 按钮不做前端权限显隐。
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { Plus, RefreshCw, Send, Trash2, X } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  SLIP_BATCH_STATUSES, SLIP_BATCH_STATUS_OPTIONS, SAL_SLIP_BATCHES, SAL_SLIP_FEEDBACKS,
  SAL_SLIP_STATS, createPayrollSlipBatch, deletePayrollSlipBatch, fetchPayrollSlipBatch,
  handlePayrollSlipFeedback, loadPayrollSlipBatches, loadPayrollSlipFeedbacks, loadPayrollSlipStats,
  queryPayrollSlipBatchesFacets, sendPayrollSlipBatch, type PayrollSlipBatchDetail,
  type PayrollSlipBatchRow, type PayrollSlipFeedbackRow, type PayrollSlipMonthStatRow,
} from '@/data/payrollSlip'
import { submitWithToast, toast } from '@/stores/toast'
import { money, yearCandidates } from '@/utils/format'

const props = defineProps<{
  /** 生效的二级签 key: batches 发放记录 / feedbacks 反馈记录 / stats 发放统计 (父层持有并写地址栏) */
  active: string
}>()

const now = new Date()
const YEAR_OPTIONS = yearCandidates(String(now.getFullYear()))

// ──── 发放记录 (服务端表头筛选 + 交叉分面) ────

const batchKeyword = shallowRef('')
const loadError = shallowRef('')
const statYearOpts = YEAR_OPTIONS.map((y) => ({ v: String(y), t: String(y) }))

const batchCols: OaCol<PayrollSlipBatchRow>[] = [
  { key: 'name', title: '批名', strong: true, filterType: 'text' },
  { key: 'period', title: '年月', filterType: 'month', text: (r) => `${r.statYear} 年 ${r.statMonth} 月` },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => r.statusText, tone: (r) => (r.status === SLIP_BATCH_STATUSES.sent ? 'ok' : 'mute') },
  { key: 'slipCount', title: '人数', num: true, filterType: 'num' },
  { key: 'confirmedCount', title: '已确认', num: true, filterType: 'num' },
  { key: 'disputedCount', title: '有异议', num: true, filterType: 'num' },
  { key: 'sentAt', title: '发送时间', filterType: 'date', text: (r) => r.sentAt || '—' },
  { key: 'op', title: '操作', type: 'actions', width: 'w-24', acts: () => [{ k: 'detail', t: '详情', icon: 'eye' }] },
]

const {
  page: batchPage, pageSize: batchSize, colFilters: batchColFilters, sort: batchSort,
  filterEpoch: batchEpoch, visibleCols: batchVisibleCols, conflictCols: batchConflictCols,
  facetLoader: batchFacetLoader, seedLabels: seedBatchLabels, reload: reloadBatches, resetAll: resetBatchAll,
} = useServerTableFilter<PayrollSlipBatchRow>({
  cols: () => batchCols,
  total: () => SAL_SLIP_BATCHES.total,
  topFilterKey: () => batchKeyword.value,
  immediate: false,
  loadPage: async (q) => {
    await loadPayrollSlipBatches({
      keyword: batchKeyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    loadError.value = ''
  },
  loadFacets: (colKey, kw, active) => queryPayrollSlipBatchesFacets(colKey, kw, active, batchKeyword.value),
  onError: (e) => {
    loadError.value = e instanceof Error && e.message ? e.message : '读取工资条批失败，请重试'
  },
})

seedBatchLabels('status', SLIP_BATCH_STATUS_OPTIONS.map((o) => [String(o.code), o.label] as const))

function clearBatchFilters(): void {
  batchKeyword.value = ''
  resetBatchAll()
}

const detailOpen = shallowRef(false)
const detail = ref<PayrollSlipBatchDetail | null>(null)
const detailLoading = shallowRef(false)
// ──── 批详情抽屉「批行明细」表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后
// 带统一分页 (批2 详情子表先例); 行集随 detail 换批, 换批回第一页; 原表为自绘轻量表 (无表头底色/
// 行线轻 border) 随壳统一 .tbl 形态, 金额三列左对齐 → num 右对齐属全仓口径归位 (批3 客户详情先例);
// 确认状态/异议色档 1 已确认 up 绿 / 2 有异议 down 红 / 0 未确认 mute 灰 (与摘要三色计数同源) ────
type SlipRow = PayrollSlipBatchDetail['slips'][number]
const slipPage = shallowRef(1)
const slipPageSize = shallowRef(20)
/** 确认状态筛选选项 ('' = 全部; 码值照后端 PayrollSlipConfirmStatusEnum: 0 未确认 / 1 已确认 / 2 有异议) */
const SLIP_CONFIRM_STATUS_OPTIONS = [
  { v: '0', t: '未确认' },
  { v: '1', t: '已确认' },
  { v: '2', t: '有异议' },
]
const slipStatus = shallowRef('')
const slipRows = computed(() => {
  const rows = detail.value?.slips ?? []
  return slipStatus.value === '' ? rows : rows.filter((s) => String(s.confirmStatus) === slipStatus.value)
})
const slipEmptyText = computed(() => (
  slipStatus.value === '' ? '这个批还没有工资条明细' : '该确认状态下没有工资条明细'
))
/** 批内总人数 (三项统计之和 = 批行数; 服务端统计单源) */
const slipTotalCount = computed(() => {
  const st = detail.value?.statistics
  return st ? st.confirmedCount + st.disputedCount + st.unconfirmedCount : 0
})
watch(detail, () => {
  slipPage.value = 1
  slipStatus.value = ''
})
watch(slipStatus, () => { slipPage.value = 1 })
const slipCols: OaCol<SlipRow>[] = [
  { key: 'employeeName', title: '员工', strong: true },
  { key: 'grossAmount', title: '应发（元）', num: true, tdClass: 'text-ink-2', text: (s) => money(s.grossAmount) },
  { key: 'taxAmount', title: '个税（元）', num: true, tdClass: 'text-ink-2', text: (s) => money(s.taxAmount) },
  { key: 'netAmount', title: '实发（元）', num: true, strong: true, text: (s) => money(s.netAmount) },
  { key: 'confirmStatus', title: '确认状态', type: 'badge', text: (s) => s.confirmStatusText, tone: (s) => (s.confirmStatus === 1 ? 'up' : s.confirmStatus === 2 ? 'down' : 'mute') },
  { key: 'feedbackText', title: '异议', tdClass: 'max-w-[180px] truncate', tip: (s) => s.feedbackText, text: (s) => s.feedbackText || '—' },
]

async function openDetail(row: PayrollSlipBatchRow): Promise<void> {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await fetchPayrollSlipBatch(row.id)
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '读取工资条批详情失败', 'err')
    detailOpen.value = false
  } finally {
    detailLoading.value = false
  }
}

async function refreshDetail(): Promise<void> {
  if (detail.value) {
    await fetchPayrollSlipBatch(detail.value.id).then((d) => { detail.value = d }).catch(() => {})
  }
  await reloadBatches()
}

async function sendBatch(): Promise<void> {
  const batch = detail.value
  if (!batch) return
  let delivered = 0
  const ok = await submitWithToast(async () => {
    delivered = await sendPayrollSlipBatch(batch.id)
  }, '')
  if (ok) toast(`工资条已发送，站内信送达 ${delivered} 人（未绑定账号的员工已跳过）`, 'ok')
  await refreshDetail()
}

const deleteId = shallowRef('')
async function removeBatch(): Promise<void> {
  if (!deleteId.value) return
  if (await submitWithToast(() => deletePayrollSlipBatch(deleteId.value), '工资条批已删除')) {
    deleteId.value = ''
    detailOpen.value = false
    await reloadBatches()
  }
}

// ──── 建批 ────

const createOpen = shallowRef(false)
const createForm = reactive({ statYear: now.getFullYear(), statMonth: now.getMonth() + 1, remark: '' })
const createBusy = shallowRef(false)
const { isDirty: createDirty } = useFormDirty(createForm, createOpen)

/** 面板动作把手 (ListPane 化): 「创建工资条批」钮住薪酬页 #tab-actions (slip/batches 签), 开窗逻辑留本面板 */
export interface PayrollSlipHandle { openCreateBatch(): void }
defineExpose<PayrollSlipHandle>({ openCreateBatch: () => { createOpen.value = true } })

watch(createOpen, (o) => {
  if (o) Object.assign(createForm, { statYear: now.getFullYear(), statMonth: now.getMonth() + 1, remark: '' })
})

async function createBatch(): Promise<void> {
  if (createBusy.value) return
  createBusy.value = true
  if (await submitWithToast(
    () => createPayrollSlipBatch(createForm.statYear, createForm.statMonth, createForm.remark),
    '工资条批已创建（未发送，行对员工不可见）')) {
    createOpen.value = false
    batchPage.value = 1
    await reloadBatches()
  }
  createBusy.value = false
}

// ──── 反馈记录 (表头筛选) ────

const fbLoaded = shallowRef(false)
const fbKeyword = shallowRef('')
const fbPage = shallowRef(1)
const fbSize = shallowRef(20)

const fbCols: OaCol<PayrollSlipFeedbackRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'batch', title: '批 / 年月', filterType: 'text', text: (r) => `${r.batchName}（${r.statYear} 年 ${r.statMonth} 月）` },
  { key: 'netAmount', title: '实发（元）', num: true, filterType: 'num', text: (r) => money(r.netAmount) },
  { key: 'feedbackText', title: '异议内容', filterType: 'text', tdClass: 'max-w-[260px]', tip: (r) => r.feedbackText },
  { key: 'feedbackAt', title: '提交时间', filterType: 'date', text: (r) => r.feedbackAt || '—' },
  { key: 'handled', title: '处理态', type: 'badge', filterType: 'enum', text: (r) => (r.feedbackHandled ? '已处理' : '未处理'), tone: (r) => (r.feedbackHandled ? 'ok' : 'down') },
  { key: 'op', title: '操作', type: 'actions', width: 'w-28' },
]

const fbFilter = useTableHeaderFilter<PayrollSlipFeedbackRow>(() => SAL_SLIP_FEEDBACKS, () => fbCols, {
  topFilterKey: () => fbKeyword.value,
})
const fbRows = computed(() => {
  const kw = fbKeyword.value.trim().toLowerCase()
  const base = fbFilter.filteredRows.value
  if (!kw) return base
  return base.filter((r) => `${r.employeeName} ${r.batchName} ${r.feedbackText}`.toLowerCase().includes(kw))
})
watch(() => [fbKeyword.value, fbFilter.colFilters.value], () => { fbPage.value = 1 })
function clearFbFilters(): void {
  fbKeyword.value = ''
  fbFilter.resetAll()
  fbPage.value = 1
}

async function runFeedbackQuery(): Promise<void> {
  try {
    await loadPayrollSlipFeedbacks('', '', '')
    loadError.value = ''
  } catch (e) {
    loadError.value = e instanceof Error && e.message ? e.message : '读取反馈台账失败，请重试'
  }
}

async function markHandled(id: string): Promise<void> {
  if (await submitWithToast(() => handlePayrollSlipFeedback(id), '已标记处理完成')) {
    await runFeedbackQuery()
  }
}

// ──── 发放统计 (年度下拉 + 表头筛选) ────

const statYear = shallowRef(String(now.getFullYear()))
const statPage = shallowRef(1)
const statSize = shallowRef(20)
watch(statYear, () => {
  statPage.value = 1
  void runStatQuery()
})
function clearStatFilter(): void {
  statYear.value = ''
  statFilter.resetAll()
  statPage.value = 1
}
const statEmptyText = computed(() => (
  statYear.value ? `${statYear.value} 年还没有已发送的工资条批` : '还没有已发送的工资条批'
))

async function runStatQuery(): Promise<void> {
  try {
    await loadPayrollSlipStats(statYear.value)
    loadError.value = ''
  } catch (e) {
    loadError.value = e instanceof Error && e.message ? e.message : '读取发放统计失败，请重试'
  }
}

const batchesLoaded = shallowRef(false)

onMounted(() => {
  if (props.active === 'batches') {
    batchesLoaded.value = true
    void reloadBatches()
  } else if (props.active === 'feedbacks') {
    fbLoaded.value = true
    void runFeedbackQuery()
  } else {
    void runStatQuery()
  }
})

watch(() => props.active, (t) => {
  if (t === 'batches' && !batchesLoaded.value) {
    batchesLoaded.value = true
    void reloadBatches()
  }
  if (t === 'feedbacks' && !fbLoaded.value) {
    fbLoaded.value = true
    void runFeedbackQuery()
  }
  if (t === 'stats') {
    void runStatQuery()
  }
})

function retryActive(): void {
  if (props.active === 'batches') void reloadBatches()
  else if (props.active === 'feedbacks') void runFeedbackQuery()
  else void runStatQuery()
}

function onBatchAct(row: PayrollSlipBatchRow, k: string): void {
  if (k === 'detail') void openDetail(row)
}

function batchIdOf(r: PayrollSlipBatchRow): string {
  return r.id
}

function feedbackIdOf(r: PayrollSlipFeedbackRow): string {
  return r.id
}

function statMonthOf(r: PayrollSlipMonthStatRow): number {
  return r.statMonth
}

const statCols: OaCol<PayrollSlipMonthStatRow>[] = [
  { key: 'statMonth', title: '月份', strong: true, num: true, filterType: 'num', text: (r) => `${r.statMonth} 月` },
  { key: 'batchCount', title: '批数', num: true, filterType: 'num' },
  { key: 'slipCount', title: '发放人数', num: true, filterType: 'num' },
  { key: 'confirmedCount', title: '已确认', num: true, filterType: 'num' },
  { key: 'disputedCount', title: '有异议', num: true, filterType: 'num' },
  { key: 'unconfirmedCount', title: '未确认', num: true, filterType: 'num' },
]

const statFilter = useTableHeaderFilter<PayrollSlipMonthStatRow>(() => SAL_SLIP_STATS, () => statCols, {
  topFilterKey: () => statYear.value,
})

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => {
  if (props.active === 'batches') {
    return {
      searchEnabled: true,
      search: batchKeyword.value,
      searchPlaceholder: '搜索批名…',
      onUpdateSearch: (v) => { batchKeyword.value = v },
      cols: batchVisibleCols.value,
      colFilters: batchColFilters.value,
      conflictCols: batchConflictCols.value,
      facetLoader: batchFacetLoader,
      onUpdateColFilters: (next) => { batchColFilters.value = next },
      onClearAll: clearBatchFilters,
    }
  }
  if (props.active === 'feedbacks') {
    return {
      searchEnabled: true,
      search: fbKeyword.value,
      searchPlaceholder: '搜索员工 / 批名 / 异议…',
      onUpdateSearch: (v) => { fbKeyword.value = v; fbPage.value = 1 },
      cols: fbCols,
      colFilters: fbFilter.colFilters.value,
      conflictCols: fbFilter.conflictCols.value,
      facetLoader: fbFilter.facetLoader,
      onUpdateColFilters: (next) => { fbFilter.colFilters.value = next; fbPage.value = 1 },
      onClearAll: clearFbFilters,
    }
  }
  return {
    cols: statCols,
    colFilters: statFilter.colFilters.value,
    conflictCols: statFilter.conflictCols.value,
    facetLoader: statFilter.facetLoader,
    onUpdateColFilters: (next) => { statFilter.colFilters.value = next; statPage.value = 1 },
    onClearAll: clearStatFilter,
  }
}))
</script>

<template>
  <!-- 单根 + 收缩链: 外层页签内容区是 flex 列, 本件根保持 flex min-h-0 让 OaTable 内滚 (照 PayrollConfigPanel 口径) -->
  <div class="flex min-h-0 flex-col gap-4">
    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
      <button
        class="btn ghost ml-2 h-7 px-2 text-[12px]"
        @click="retryActive"
      >
        <RefreshCw class="h-3.5 w-3.5" /> 重试
      </button>
    </div>
    <!-- ──── 发放记录 ──── -->
    <ListPane
      v-show="props.active === 'batches'"
      v-model:search="batchKeyword"
      v-model:col-filters="batchColFilters"
      v-model:sort="batchSort"
      v-model:page="batchPage"
      v-model:page-size="batchSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索批名…"
      :cols="batchVisibleCols"
      :rows="SAL_SLIP_BATCHES.rows"
      :total="SAL_SLIP_BATCHES.total"
      :facet-loader="batchFacetLoader"
      :conflict-cols="batchConflictCols"
      :filter-epoch="batchEpoch"
      :row-key="batchIdOf"
      empty-text="还没有工资条批"
      @reset="clearBatchFilters"
      @act="onBatchAct"
    >
      <template #cell-disputedCount="{ row }">
        <span
          v-if="row.disputedCount"
          class="badge down"
        >{{ row.disputedCount }}</span>
        <span
          v-else
          class="text-ink-2"
        >0</span>
      </template>
    </ListPane>

    <!-- ──── 反馈记录 ──── -->
    <ListPane
      v-show="props.active === 'feedbacks'"
      v-model:search="fbKeyword"
      v-model:col-filters="fbFilter.colFilters.value"
      v-model:sort="fbFilter.sort.value"
      v-model:page="fbPage"
      v-model:page-size="fbSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索员工 / 批名 / 异议…"
      :cols="fbCols"
      :rows="fbRows"
      :facet-loader="fbFilter.facetLoader"
      :conflict-cols="fbFilter.conflictCols.value"
      :filter-epoch="fbFilter.filterEpoch.value"
      :row-key="feedbackIdOf"
      empty-text="还没有员工异议；员工在门户「我的工资条」提交异议后会出现在这里"
      @reset="clearFbFilters"
    >
      <template #cell-op="{ row }">
        <div class="flex justify-end">
          <button
            v-if="!row.feedbackHandled"
            class="btn blue sm"
            type="button"
            @click="markHandled(row.id)"
          >
            标记已处理
          </button>
          <span
            v-else
            class="text-[12px] text-ink-3"
          >{{ row.handledAt }}</span>
        </div>
      </template>
    </ListPane>

    <!-- ──── 发放统计 ──── -->
    <div
      v-if="hasFilterRail && props.active === 'stats'"
      class="flex flex-wrap items-center gap-2"
    >
      <OaSelect
        v-model="statYear"
        size="md"
        class="iw-s"
        placeholder="全部年度"
        :options="statYearOpts"
      />
    </div>
    <ListPane
      v-show="props.active === 'stats'"
      v-model:col-filters="statFilter.colFilters.value"
      v-model:sort="statFilter.sort.value"
      v-model:page="statPage"
      v-model:page-size="statSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      :cols="statCols"
      :rows="statFilter.filteredRows.value"
      :facet-loader="statFilter.facetLoader"
      :conflict-cols="statFilter.conflictCols.value"
      :filter-epoch="statFilter.filterEpoch.value"
      :row-key="statMonthOf"
      :empty-text="statEmptyText"
      @reset="clearStatFilter"
    >
      <template #top-left>
        <OaSelect
          v-model="statYear"
          size="md"
          class="iw-s"
          placeholder="全部年度"
          :options="statYearOpts"
        />
      </template>
    </ListPane>

    <!-- ──── 批详情抽屉 ──── -->
    <Drawer
      :open="detailOpen"
      size="lg"
      module="finance"
      :title="detail ? `工资条批 · ${detail.name}` : '工资条批'"
      @close="detailOpen = false"
    >
      <div
        v-if="detailLoading"
        class="text-[12.5px] text-ink-3"
      >
        正在读取批详情…
      </div>
      <div
        v-else-if="detail"
        class="space-y-3"
      >
        <OaModalCard tone="accent">
          <div class="flex flex-wrap items-center gap-x-5 gap-y-2 text-[12.5px] text-ink-2">
            <span>
              状态：
              <span
                class="badge"
                :class="detail.status === SLIP_BATCH_STATUSES.sent ? 'up' : 'mute'"
              >{{ detail.statusText }}</span>
            </span>
            <span>总数 <b class="text-ink">{{ slipTotalCount }}</b></span>
            <span class="badge up">已确认 <b>{{ detail.statistics.confirmedCount }}</b></span>
            <span class="badge down">有异议 <b>{{ detail.statistics.disputedCount }}</b></span>
            <span class="badge warn">未确认 <b>{{ detail.statistics.unconfirmedCount }}</b></span>
            <span>实发合计 <b class="text-ink">{{ money(detail.statistics.netTotal) }}</b> 元</span>
            <span
              v-if="detail.sentAt"
            >发送时间 {{ detail.sentAt }}</span>
          </div>
          <div class="mt-3 flex flex-wrap gap-2">
            <button
              v-if="detail.status === SLIP_BATCH_STATUSES.draft"
              class="btn primary h-8"
              @click="sendBatch"
            >
              <Send class="h-3.5 w-3.5" />
              发送工资条（站内信）
            </button>
            <button
              v-if="detail.status === SLIP_BATCH_STATUSES.draft"
              class="btn ghost h-8 text-down"
              @click="deleteId = detail.id"
            >
              <Trash2 class="h-3.5 w-3.5" /> 删除批
            </button>
          </div>
        </OaModalCard>
        <div class="flex items-center gap-2">
          <span class="text-[12.5px] font-semibold text-ink-2">确认状态</span>
          <OaSelect
            v-model="slipStatus"
            size="md"
            class="w-40"
            :options="SLIP_CONFIRM_STATUS_OPTIONS"
            placeholder="全部确认状态"
          />
        </div>
        <OaModalCard tone="table">
          <OaTable
            v-model:page="slipPage"
            v-model:page-size="slipPageSize"
            :cap="false"
            :cols="slipCols"
            :rows="slipRows"
            :row-key="(s: SlipRow) => s.id"
            :empty-text="slipEmptyText"
          />
        </OaModalCard>
      </div>
    </Drawer>

    <!-- ──── 建批抽屉 ──── -->
    <Drawer
      :open="createOpen"
      size="sm"
      module="finance"
      title="创建工资条批"
      :dirty="createDirty"
      :busy="createBusy"
      @close="createOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="统计年"
              required
            >
              <input
                v-model.number="createForm.statYear"
                type="number"
                min="1970"
                max="2100"
                class="inp h-9 w-full text-[13px]"
              >
            </OaFormField>
            <OaFormField
              label="统计月"
              required
            >
              <input
                v-model.number="createForm.statMonth"
                type="number"
                min="1"
                max="12"
                class="inp h-9 w-full text-[13px]"
              >
            </OaFormField>
          </div>
          <OaFormField label="备注">
            <input
              v-model="createForm.remark"
              maxlength="200"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="createOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="createBusy"
            @click="createBatch"
          >
            <Plus class="h-3.5 w-3.5" /> {{ createBusy ? '创建中…' : '创建工资条批' }}
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="deleteId"
      title="删除这个工资条批"
      consequence="删除后批与批行一并消失（月度计薪单不受影响）。"
      ok-text="确认删除"
      @close="deleteId = ''"
      @ok="removeBatch"
    />
  </div>
</template>
