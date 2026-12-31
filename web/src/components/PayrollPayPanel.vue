<script setup lang="ts">
// 工资发放面板 (刀6 V155): 批次分页 + 建批弹窗 + 批详情抽屉 (批行明细 + 发放统计 + 直发/删除/银行代发)。
// 批行是月度单快照不回写 (原站「发放表不会影响工资表」); 审批通道刀9 接, 本刀直发通道。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { CreditCard, Download, Plus, RefreshCw, Send, Trash2, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { SAL_EMPLOYEES } from '@/data/payroll'
import {
  PAY_BATCH_STATUSES, PAY_BATCH_STATUS_OPTIONS, SAL_PAY_BATCH, SAL_PAY_BATCHES,
  createPayrollPayBatch, deletePayrollPayBatch, exportPayrollBankCsv, fetchPayrollPayBatch,
  loadPayrollPayBatches, payBatchStatusTone, payPayrollBatch, queryPayrollPayBatchesFacets,
  submitPayrollBatchApproval, type PayrollPayBatchRow, type PayrollPaySlipRow,
} from '@/data/payrollPay'
import { submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const keyword = shallowRef('')
const loadError = ref('')
const now = new Date()

// ──── 批详情抽屉「批行明细」表 ────
const paySlipPage = shallowRef(1)
const paySlipPageSize = shallowRef(20)
watch(() => SAL_PAY_BATCH.row, () => { paySlipPage.value = 1 })
const paySlipCols: OaCol<PayrollPaySlipRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, text: (s) => s.employeeName },
  { key: 'bank', title: '银行 / 卡号', tdClass: 'text-ink-2', text: (s) => `${s.bankName || '—'} / ${s.wageCardNo || '—'}` },
  { key: 'grossAmount', title: '应发（元）', num: true, tdClass: 'text-ink-2', text: (s) => money(s.grossAmount) },
  { key: 'taxAmount', title: '个税（元）', num: true, tdClass: 'text-ink-2', text: (s) => money(s.taxAmount) },
  { key: 'netPay', title: '实发（元）', num: true, strong: true, text: (s) => money(s.netPay) },
]

// ──── 建批弹窗 ────

const createOpen = shallowRef(false)
const createForm = reactive({ statYear: now.getFullYear(), statMonth: now.getMonth() + 1, remark: '' })
const createEmployeeIds = ref<string[]>([])
const createBusy = shallowRef(false)
const { isDirty: createDirty } = useFormDirty(
  () => ({
    statYear: createForm.statYear,
    statMonth: createForm.statMonth,
    remark: createForm.remark,
    employeeIds: [...createEmployeeIds.value],
  }),
  createOpen,
)

/** 面板动作把手 (ListPane 化): 「创建发放批」钮住薪酬页 #tab-actions (monthly/pay 签), 开窗逻辑留本面板 */
export interface PayrollPayHandle { openCreate(): void }
defineExpose<PayrollPayHandle>({ openCreate: () => { createOpen.value = true } })

watch(createOpen, (o) => {
  if (o) {
    Object.assign(createForm, { statYear: now.getFullYear(), statMonth: now.getMonth() + 1, remark: '' })
    createEmployeeIds.value = []
  }
})

function toggleEmployee(id: string): void {
  const at = createEmployeeIds.value.indexOf(id)
  if (at >= 0) createEmployeeIds.value.splice(at, 1)
  else createEmployeeIds.value.push(id)
}

async function createBatch(): Promise<void> {
  if (createBusy.value) return
  createBusy.value = true
  if (await submitWithToast(
    () => createPayrollPayBatch({
      statYear: createForm.statYear, statMonth: createForm.statMonth,
      employeeIds: [...createEmployeeIds.value], remark: createForm.remark,
    }), '发放批已创建')) {
    createOpen.value = false
  }
  createBusy.value = false
}

// ──── 批详情抽屉 ────

const detailOpen = shallowRef(false)
const detailLoading = shallowRef(false)
async function openDetail(row: PayrollPayBatchRow): Promise<void> {
  detailOpen.value = true
  detailLoading.value = true
  try {
    await fetchPayrollPayBatch(row.id)
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '读取发放批详情失败', 'err')
    detailOpen.value = false
  } finally {
    detailLoading.value = false
  }
}

async function refreshDetail(): Promise<void> {
  if (SAL_PAY_BATCH.row) {
    await fetchPayrollPayBatch(SAL_PAY_BATCH.row.id).catch(() => {})
  }
  await reload()
}

// ──── 直发 / 删除 / 银行代发 ────

async function confirmPay(): Promise<void> {
  const batch = SAL_PAY_BATCH.row
  if (!batch) return
  if (await submitWithToast(() => payPayrollBatch(batch.id), '发放批已发放')) {
    await refreshDetail()
  }
}

/** 提交发放审批 (V159: 1→2 审批中; 通过置已发放, 驳回置审批拒绝) */
async function submitApproval(): Promise<void> {
  const batch = SAL_PAY_BATCH.row
  if (!batch) return
  if (await submitWithToast(() => submitPayrollBatchApproval(batch.id),
    '已提交发放审批（批转「审批中」，通过后自动置已发放）')) {
    await refreshDetail()
  }
}

const deleteId = shallowRef('')
async function removeBatch(): Promise<void> {
  if (!deleteId.value) return
  if (await submitWithToast(() => deletePayrollPayBatch(deleteId.value), '发放批已删除')) {
    deleteId.value = ''
    detailOpen.value = false
  }
}

const exportBusy = shallowRef(false)
async function exportBank(): Promise<void> {
  if (!SAL_PAY_BATCH.row || exportBusy.value) return
  exportBusy.value = true
  try {
    const missing = await exportPayrollBankCsv(SAL_PAY_BATCH.row.id)
    if (missing > 0) toast(`已导出；其中 ${missing} 行员工卡号为空，请补录后重新导出`, 'warn')
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '导出银行代发文件失败', 'err')
  } finally {
    exportBusy.value = false
  }
}

// ──── 批次列表 (OaTable 统一壳, 列表控件统一刀2批3: 服务端分页区内滚);
// 批详情抽屉内的批行明细小表是弹窗抽屉内表, 归刀4 不迁 ────

function batchIdOf(r: PayrollPayBatchRow): string {
  return r.id
}

const batchCols: OaCol<PayrollPayBatchRow>[] = [
  { key: 'name', title: '批名', strong: true, filterType: 'text' },
  { key: 'month', title: '发放月份', filterType: 'month', text: (r) => `${r.statYear} 年 ${r.statMonth} 月` },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => r.statusText, tone: (r) => payBatchStatusTone(r.status) },
  { key: 'employeeCount', title: '人数', num: true, filterType: 'num' },
  { key: 'totalNet', title: '实发合计（元）', num: true, filterType: 'num', text: (r) => money(r.totalNet) },
  { key: 'payDate', title: '实发日期', filterType: 'date', text: (r) => r.payDate || '—' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-20',
    acts: () => [{ k: 'detail', t: '详情', icon: 'eye' }],
  },
]

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, reload, resetAll,
} = useServerTableFilter<PayrollPayBatchRow>({
  cols: () => batchCols,
  total: () => SAL_PAY_BATCHES.total,
  topFilterKey: () => keyword.value,
  immediate: true,
  loadPage: async (q) => {
    await loadPayrollPayBatches({
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    loadError.value = ''
  },
  loadFacets: (colKey, kw, active) => queryPayrollPayBatchesFacets(colKey, kw, active, keyword.value),
  onError: (e) => {
    loadError.value = e instanceof Error && e.message ? e.message : '读取发放批次失败，请重试'
  },
})

seedLabels('status', PAY_BATCH_STATUS_OPTIONS.map((o) => [String(o.code), o.label] as const))

function clearAll(): void {
  keyword.value = ''
  resetAll()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索批名…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearAll,
})))

function onBatchAct(row: PayrollPayBatchRow, key: string): void {
  if (key === 'detail') void openDetail(row)
}
</script>

<template>
  <div class="space-y-4">
    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
      <button
        class="btn ghost ml-2 h-7 px-2 text-[12px]"
        @click="reload()"
      >
        <RefreshCw class="h-3.5 w-3.5" /> 重试
      </button>
    </div>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索批名…"
      :cols="visibleCols"
      :rows="SAL_PAY_BATCHES.rows"
      :total="SAL_PAY_BATCHES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="batchIdOf"
      empty-text="还没有发放批"
      @reset="clearAll"
      @act="onBatchAct"
    />

    <!-- ──── 批详情抽屉 ──── -->
    <Drawer
      :open="detailOpen"
      size="lg"
      module="finance"
      :title="SAL_PAY_BATCH.row ? `发放批 · ${SAL_PAY_BATCH.row.name}` : '发放批'"
      @close="detailOpen = false"
    >
      <div
        v-if="detailLoading"
        class="text-[12.5px] text-ink-3"
      >
        正在读取批详情…
      </div>
      <div
        v-else-if="SAL_PAY_BATCH.row"
        class="space-y-3"
      >
        <OaModalCard tone="accent">
          <div class="flex flex-wrap items-center gap-x-5 gap-y-2 text-[12.5px] text-ink-2">
            <span>
              状态：
              <span
                class="badge"
                :class="payBatchStatusTone(SAL_PAY_BATCH.row.status)"
              >{{ SAL_PAY_BATCH.row.statusText }}</span>
            </span>
            <span>本次发放 <b class="text-ink">{{ money(SAL_PAY_BATCH.row.statistics.batchNet) }}</b> 元</span>
            <span>剩余待发放 <b class="text-ink">{{ money(SAL_PAY_BATCH.row.statistics.remainingNet) }}</b> 元</span>
            <span>总计薪 <b class="text-ink">{{ money(SAL_PAY_BATCH.row.statistics.confirmedTotal) }}</b> 元</span>
            <span
              v-if="SAL_PAY_BATCH.row.payDate"
            >实发日期 {{ SAL_PAY_BATCH.row.payDate }}</span>
          </div>
          <div class="mt-3 flex flex-wrap gap-2">
            <button
              v-if="SAL_PAY_BATCH.row.status === PAY_BATCH_STATUSES.pending"
              class="btn primary h-8"
              @click="confirmPay"
            >
              <CreditCard class="h-3.5 w-3.5" /> 确认发放
            </button>
            <button
              v-if="SAL_PAY_BATCH.row.status === PAY_BATCH_STATUSES.pending"
              class="btn ghost h-8"
              @click="submitApproval"
            >
              <Send class="h-3.5 w-3.5" /> 提交发放审批
            </button>
            <button
              class="btn ghost h-8"
              :disabled="exportBusy"
              @click="exportBank"
            >
              <Download class="h-3.5 w-3.5" />
              银行代发 CSV
            </button>
            <button
              v-if="SAL_PAY_BATCH.row.status === PAY_BATCH_STATUSES.pending
                || SAL_PAY_BATCH.row.status === PAY_BATCH_STATUSES.rejected"
              class="btn ghost h-8 text-down"
              @click="deleteId = SAL_PAY_BATCH.row.id"
            >
              <Trash2 class="h-3.5 w-3.5" /> 删除批
            </button>
          </div>
        </OaModalCard>
        <OaModalCard tone="table">
          <OaTable
            v-model:page="paySlipPage"
            v-model:page-size="paySlipPageSize"
            :cap="false"
            :cols="paySlipCols"
            :rows="SAL_PAY_BATCH.row.slips"
            :row-key="(s: PayrollPaySlipRow) => s.id"
            empty-text="这个批还没有发放明细"
          />
        </OaModalCard>
      </div>
    </Drawer>

    <!-- ──── 建批弹窗 ──── -->
    <Drawer
      :open="createOpen"
      size="sm"
      module="finance"
      title="创建发放批"
      :dirty="createDirty"
      :busy="createBusy"
      @close="createOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="发放年"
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
              label="发放月"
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
          <OaFormField label="发放人员（不选 = 全部已确认单）">
            <div class="flex max-h-40 flex-wrap gap-1.5 overflow-y-auto rounded-[10px] border border-line p-3">
              <button
                v-for="e in SAL_EMPLOYEES"
                :key="e.id"
                class="badge"
                :class="createEmployeeIds.includes(e.id) ? 'info' : 'mute'"
                type="button"
                @click="toggleEmployee(e.id)"
              >
                {{ e.name }}
              </button>
              <span
                v-if="!SAL_EMPLOYEES.length"
                class="text-[11.5px] text-ink-3"
              >
                员工候选加载中或为空
              </span>
            </div>
          </OaFormField>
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
            <Plus class="h-3.5 w-3.5" /> {{ createBusy ? '创建中…' : '创建发放批' }}
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="deleteId"
      title="删除这个发放批"
      consequence="删除后批与批行一并消失。"
      ok-text="确认删除"
      @close="deleteId = ''"
      @ok="removeBatch"
    />
  </div>
</template>
