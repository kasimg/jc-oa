<script setup lang="ts">
// 客户结算明细抽屉 (ticket 06 重构; 嵌套叠层 z-[60]):
// 标题只显示唯一归属月, 去掉切月联动/新增结算期/普通月份多期切换; 存量同月多笔需主动选择原记录;
// 当月期间: 自然月/跨月只读实际或预计期间, 手动指定输入起止日期, 「调整期间」仅改当月起止;
// 顶部合计条 + 申请摘要条 + 单表同轴 (客户计价行 + 执行侧子行) + 保存/取消/未保存保护 + 审批快捷入口。
import { computed, onBeforeUnmount, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import SettleCustomerLegacyPicker from '@/components/SettleCustomerLegacyPicker.vue'
import SettleCustomerEntryMeta from '@/components/SettleCustomerEntryMeta.vue'
import SettleCustomerApprovalStack from '@/components/SettleCustomerApprovalStack.vue'
import SettleCustomerExecToggle from '@/components/SettleCustomerExecToggle.vue'
import SettleCustomerSummaryBar from '@/components/SettleCustomerSummaryBar.vue'
import SettleCustomerPriceCell from '@/components/SettleCustomerPriceCell.vue'
import SettleCustomerRecordPanel from '@/components/SettleCustomerRecordPanel.vue'
import SettleCustomerPricingPicker from '@/components/SettleCustomerPricingPicker.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useSettleCustomerApproval } from '@/components/useSettleCustomerApproval'
import { useSettleCustomerLineEditor } from '@/components/useSettleCustomerLineEditor'
import { useSettleCustomerTable, type TableRow } from '@/components/useSettleCustomerTable'
import {
  customerDiff,
  customerMonthTotal,
  cyclePeriodOf,
  periodDraftLines,
  periodInputError,
  round2,
  SETTLE_CUSTOMER_CONFIRM_Z,
  SETTLE_CUSTOMER_DETAIL_Z,
  toSaveLines,
} from '@/biz/settleCustomer'
import { applyTone } from '@/biz/settle'
import { bootErrorText } from '@/data/helpers'
import { groupPriceChangesByItem, readCustomerPriceChanges, type PricingHistoryRow } from '@/data/pricingHistory'
import {
  readSettleCustomer,
  saveSettleCustomer,
  type SettleCustomerPeriod,
  type SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { money } from '@/utils/format'
import { decText } from '@/biz/decimal'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ project: Project | null; month: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const seq = reqSeq()
const activeMonth = shallowRef('')
const view = shallowRef<SettleCustomerView | null>(null)
const priceChanges = shallowRef<Record<string, PricingHistoryRow[]>>({})
const {
  lines, drafts, setLines, onArInput, onQtyInput, onCoefInput, onBonusInput, onRemarkInput,
  addSplitLine, addPricingLine, activeLines,
} = useSettleCustomerLineEditor()
const loading = shallowRef(false)
const busy = shallowRef(false)
const loadErr = shallowRef('')
const formErr = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
/** 放弃修改确认框 (关闭 / 切换记录); 模式空 = 未弹 */
const confirmOpen = shallowRef(false)
const confirmMode = shallowRef<'' | 'close' | 'drawer-close' | 'record' | 'back'>('')
const pendingRecordId = shallowRef('')
const editingPeriodId = shallowRef('')
const periodStart = shallowRef('')
const periodEnd = shallowRef('')
const periodReason = shallowRef('')
const periodMode = shallowRef<'detail' | 'gross'>('detail')
const periodGross = shallowRef<string | number>('')
const periodRemark = shallowRef('')
const isGross = computed(() => periodMode.value === 'gross')
const isLegacyMulti = computed(() => (view.value?.periods?.length ?? 0) > 1)
const legacyUnselected = computed(() => isLegacyMulti.value && !editingPeriodId.value)
const savedMonthTotal = computed(() => (legacyUnselected.value ? round2(Number(view.value?.total) || 0) : null))
const selectedPeriod = computed<SettleCustomerPeriod | null>(() => {
  const hit = (view.value?.periods ?? []).find((p) => p.id === editingPeriodId.value)
  return hit ?? null
})
const detailTitle = computed(() => {
  const verb = view.value ? (view.value.exists ? '修改' : '录入') : ''
  return `${verb}客户结算 · ${activeMonth.value}`
})
const confirmConsequence = computed(() => {
  if (confirmMode.value === 'record' || confirmMode.value === 'back') return '切换记录后本次填写的内容将丢失。'
  return '关闭后本次填写的内容将丢失。'
})
const confirmOkText = computed(() => (confirmMode.value === 'drawer-close' ? '放弃并关闭' : '放弃改动'))
const canRevealDisabled = computed(() => !!editingPeriodId.value)
const pricingOptions = computed(() => view.value?.pricingOptions ?? [])
const usedLineKeys = computed(() => lines.value.map((l) => String(l.customerPricingId ?? '').trim() || l.pricingKey))
const { isDirty, capture } = useFormDirty(
  () => ({ periodId: editingPeriodId.value, lines: lines.value, drafts: drafts.value,
    periodStart: periodStart.value, periodEnd: periodEnd.value, periodReason: periodReason.value,
    periodMode: periodMode.value, periodGross: periodGross.value, periodRemark: periodRemark.value }),
  open,
)
const dirtyNow = computed(() => isDirty())
const projectName = computed(() => props.project?.name ?? '')
const hasApply = computed(() => !!view.value?.apply)
const customerEntered = computed(() => view.value?.exists === true)
const grossTotal = computed(() => round2(Number(periodGross.value) || 0))
const {
  rows, cols, rowClassOf, totals, footCells, hasExecRows, isExecExpanded, toggleExec,
} = useSettleCustomerTable({
  view, lines, customerEntered, gross: isGross, grossTotal, period: selectedPeriod,
})
const total = computed(() => (isGross.value ? grossTotal.value : totals.value.final))
const bonusText = computed(() => `${totals.value.bonus > 0 ? '+' : ''}${money(totals.value.bonus)}`)
const supplierTotal = computed(() => round2(Number(view.value?.supplierTotal) || 0))
const pendingTotal = computed(() => round2(Number(view.value?.pendingTotal) || 0))
const totalDiff = computed(() => (customerEntered.value
  ? customerDiff(customerMonthTotal(view.value?.total, view.value?.periods, editingPeriodId.value, total.value), supplierTotal.value)
  : null))
/** 只回填执行侧三键 (apply/supplierTotal/supplierLines), 客户明细与草稿输入原位保留 (W11) */
async function refreshExec(): Promise<void> {
  const p = props.project
  if (!p || !activeMonth.value) return
  const my = seq.next()
  try {
    const v = await readSettleCustomer(p.id, activeMonth.value)
    if (!seq.isLatest(my)) return
    const cur = view.value
    view.value = cur
        ? { ...cur, apply: v.apply, supplierTotal: v.supplierTotal, supplierLines: v.supplierLines, pendingTotal: v.pendingTotal }
        : v
  } catch { /* 审批已成功并回执; 执行侧本次没刷到就留旧值, 重开抽屉重取 */ }
}
const {
  applyRows, applyRow, showApprovalBtn, saving, approvalOpen,
  passId, passErr, rejectId, rejectNote, rejectMsg, withdrawAsk, initOpen, initRow,
  passTarget, rejectTarget, startPass, startReject, askWithdraw,
  openResubmit, closeInit, confirmPass, confirmReject, confirmWithdraw,
  onResubmitSaved, resetState: resetApprovalState,
} = useSettleCustomerApproval({
  view,
  onApproved: async () => { await refreshExec(); emit('saved') },
})

async function load(): Promise<void> {
  const p = props.project
  if (!p || !activeMonth.value) return
  const my = seq.next()
  loading.value = true
  loadErr.value = ''
  formErr.value = ''
  try {
    const v = await readSettleCustomer(p.id, activeMonth.value)
    if (!seq.isLatest(my)) return
    view.value = v
    initPeriodEditor(v)
    capture()
    void readCustomerPriceChanges(p.id).then((list) => {
      if (seq.isLatest(my)) priceChanges.value = groupPriceChangesByItem(list)
    }).catch(() => { /* 调价历史读取失败仅不显示提示, 不阻断客户结算录入 */ })
  } catch (e) {
    if (!seq.isLatest(my)) return
    view.value = null
    setLines([])
    resetPeriodEditor()
    loadErr.value = bootErrorText(e)
    capture()
  } finally {
    if (seq.isLatest(my)) loading.value = false
  }
}

function resetPeriodEditor(): void {
  editingPeriodId.value = ''
  periodStart.value = ''
  periodEnd.value = ''
  periodReason.value = ''
  periodMode.value = 'detail'
  periodGross.value = ''
  periodRemark.value = ''
}

function applyPeriodToEditor(p: SettleCustomerPeriod): void {
  editingPeriodId.value = p.id
  periodStart.value = p.startOn
  periodEnd.value = p.endOn
  periodReason.value = ''
  periodMode.value = p.mode === 'gross' ? 'gross' : 'detail'
  periodGross.value = p.mode === 'gross' ? String(p.amount) : ''
  periodRemark.value = p.remark ?? ''
  setLines(periodDraftLines(p))
}

function initPeriodEditor(v: SettleCustomerView): void {
  const periods = v.periods ?? []
  if (periods.length > 1) {
    // 存量同月多笔: 不默认选中任何一笔, 由经办人主动选择原记录逐笔更正
    resetPeriodEditor()
    setLines([])
    return
  }
  if (periods.length === 1) {
    applyPeriodToEditor(periods[0] as SettleCustomerPeriod)
    return
  }
  resetPeriodEditor()
  // 未录入月份按项目默认周期只读预览 (手动指定不预填)
  const preview = cyclePeriodOf(v.customerCycle?.type ?? 'monthly',
    v.customerCycle?.startDay, v.customerCycle?.endDay, activeMonth.value)
  if (preview) {
    periodStart.value = preview.startOn
    periodEnd.value = preview.endOn
  }
  setLines(v.lines)
}

function loadRecord(id: string): void {
  const p = (view.value?.periods ?? []).find((x) => x.id === id)
  if (!p) return
  formErr.value = ''
  applyPeriodToEditor(p)
  capture()
}

function choosePeriod(id: string): void {
  if (busy.value || id === editingPeriodId.value) return
  if (!editingPeriodId.value || !isDirty()) {
    loadRecord(id)
    return
  }
  pendingRecordId.value = id
  confirmMode.value = 'record'
  confirmOpen.value = true
}

function resetToChooser(): void {
  resetPeriodEditor()
  setLines([])
  formErr.value = ''
  capture()
}

function addPricingOption(option: Parameters<typeof addPricingLine>[0]): void {
  addPricingLine(option)
}

function backToChooser(): void {
  if (busy.value) return
  if (isDirty()) {
    confirmMode.value = 'back'
    confirmOpen.value = true
    return
  }
  resetToChooser()
}

useResetOnOpen(open, () => {
  activeMonth.value = props.month || ''
  view.value = null
  priceChanges.value = {}
  setLines([])
  loadErr.value = ''
  formErr.value = ''
  loading.value = false
  busy.value = false
  page.value = 1
  pageSize.value = 20
  confirmOpen.value = false
  confirmMode.value = ''
  pendingRecordId.value = ''
  resetPeriodEditor()
  resetApprovalState()
  void load()
})

function closeDetail(): void {
  confirmOpen.value = false
  confirmMode.value = ''
  pendingRecordId.value = ''
  open.value = false
}
function onMoved(): void {
  open.value = false
  emit('saved')
}
function requestExit(): void {
  if (busy.value) return
  if (isDirty()) {
    confirmMode.value = 'close'
    confirmOpen.value = true
    return
  }
  closeDetail()
}

/** Drawer 遮罩/× 关闭接管: 与底部取消/返回/切换记录共用同一个确认出口 */
function requestDrawerClose(): void {
  if (busy.value) return
  if (isDirty()) {
    confirmMode.value = 'drawer-close'
    confirmOpen.value = true
    return
  }
  closeDetail()
}

function cancelConfirm(): void {
  confirmOpen.value = false
  confirmMode.value = ''
  pendingRecordId.value = ''
}

let escListener: ((e: KeyboardEvent) => void) | null = null
function bindEsc(on: boolean): void {
  if (typeof window === 'undefined') return
  if (on && !escListener) {
    escListener = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !e.defaultPrevented && !confirmOpen.value && !confirmMode.value) {
        requestDrawerClose()
      }
    }
    window.addEventListener('keydown', escListener)
  } else if (!on && escListener) {
    window.removeEventListener('keydown', escListener)
    escListener = null
  }
}
watch(open, (v) => bindEsc(Boolean(v)), { immediate: true })
onBeforeUnmount(() => bindEsc(false))

function confirmDiscard(): void {
  const mode = confirmMode.value
  const target = pendingRecordId.value
  confirmOpen.value = false
  confirmMode.value = ''
  pendingRecordId.value = ''
  if (mode === 'record' && target) loadRecord(target)
  else if (mode === 'back') resetToChooser()
  else if (mode === 'close' || mode === 'drawer-close') closeDetail()
}

async function save(): Promise<void> {
  const p = props.project
  if (busy.value || loading.value || !p || !view.value) return
  if (isLegacyMulti.value && !editingPeriodId.value) {
    formErr.value = '存量同月多笔，请先选择要更正的原记录'
    return
  }
  const targetMonth = activeMonth.value
  const existing = selectedPeriod.value
  const active = activeLines()
  const msg = periodInputError({
    month: targetMonth, startOn: periodStart.value, endOn: periodEnd.value, lines: active,
    mode: periodMode.value, grossTotal: periodGross.value,
    recordId: editingPeriodId.value || undefined, reason: periodReason.value, existing,
  })
  if (msg) {
    formErr.value = msg
    return
  }
  busy.value = true
  formErr.value = ''
  const includeMode = isGross.value || existing?.mode === 'gross'
  const ok = await submitWithToast(async () => {
    try {
      await saveSettleCustomer({
        project: p.id,
        month: targetMonth,
        startOn: periodStart.value.trim(),
        endOn: periodEnd.value.trim(),
        ...(periodRemark.value.trim() !== '' || existing?.remark ? { remark: periodRemark.value.trim() } : {}),
        ...(includeMode ? { mode: periodMode.value } : {}),
        ...(isGross.value
          ? { grossTotal: String(periodGross.value).trim(), lines: [] }
          : { lines: toSaveLines(active) }),
        ...(editingPeriodId.value ? { recordId: editingPeriodId.value, reason: periodReason.value.trim() } : {}),
        ...(editingPeriodId.value && existing?.version != null ? { version: existing.version } : {}),
      })
    } catch (e) {
      formErr.value = e instanceof Error ? e.message : String(e)
      throw e
    }
  }, '客户结算已保存')
  busy.value = false
  if (ok) {
    open.value = false
    emit('saved')
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    :title="detailTitle"
    :z-index="SETTLE_CUSTOMER_DETAIL_Z"
    :busy="busy"
    :before-close="requestDrawerClose"
    @close="open = false"
  >
    <template #subtitle>
      {{ projectName }}
    </template>

    <div class="mt-4 space-y-4">
      <SettleCustomerLegacyPicker
        v-if="isLegacyMulti"
        :periods="view?.periods ?? []"
        :editing-id="editingPeriodId"
        @select="choosePeriod"
        @back="backToChooser"
      />

      <template v-if="view && (!isLegacyMulti || editingPeriodId)">
        <div class="flex items-center gap-2">
          <span
            class="badge"
            :class="view.exists ? 'warn' : ''"
          >{{ view.exists ? '修改' : '录入' }}</span>
        </div>
        <SettleCustomerEntryMeta
          :key="`${activeMonth}:${editingPeriodId}:${view.periods?.length ?? 0}`"
          v-model:start-on="periodStart"
          v-model:end-on="periodEnd"
          v-model:reason="periodReason"
          v-model:mode="periodMode"
          v-model:gross-total="periodGross"
          v-model:remark="periodRemark"
          :month="activeMonth"
          :cycle="view.customerCycle ?? null"
          :existing="selectedPeriod"
          :editing-id="editingPeriodId"
        />
      </template>

      <SettleCustomerRecordPanel
        v-if="view && selectedPeriod"
        :project="props.project?.id ?? ''"
        :period="selectedPeriod"
        :record-id="selectedPeriod.id"
        :month="selectedPeriod.attributionMonth || activeMonth"
        :version="selectedPeriod.version"
        :move-disabled="dirtyNow"
        @moved="onMoved"
      />

      <SettleCustomerSummaryBar
        :is-gross="isGross"
        :total="total"
        :amount="totals.amount"
        :scaled="totals.scaled"
        :bonus-text="bonusText"
        :supplier-total="supplierTotal"
        :pending-total="pendingTotal"
        :total-diff="totalDiff"
        :has-apply="hasApply"
        :has-view="!!view"
        :saved-month-total="savedMonthTotal"
      />


      <div class="flex flex-wrap items-center gap-x-4 gap-y-1 rounded border border-line px-3 py-2 text-[12.5px] text-ink-2">
        <template v-if="view && view.apply">
          <span>结算月份 {{ activeMonth }}</span>
          <span>申请单号 {{ view.apply.key || '—' }}</span>
          <span
            class="badge"
            :class="applyTone(view.apply.state)"
          >{{ view.apply.state || '—' }}</span>
          <span>供应商 {{ view.apply.supplierCount }} 家</span>
          <button
            v-if="showApprovalBtn"
            type="button"
            class="btn sm primary ml-auto"
            @click="approvalOpen = true"
          >
            审批结算申请
          </button>
        </template>
        <span v-else-if="view">当月还没有结算申请</span>
      </div>

      <Banner
        v-if="loadErr"
        tone="down"
      >
        客户结算加载失败：{{ loadErr }}
        <template #actions>
          <button
            type="button"
            class="btn xs"
            @click="load"
          >
            重试
          </button>
        </template>
      </Banner>

      <div
        v-if="formErr"
        class="text-[12.5px] font-semibold text-down"
      >
        {{ formErr }}
      </div>

      <SettleCustomerPricingPicker
        v-if="view && !isGross && (!isLegacyMulti || editingPeriodId)"
        :key="editingPeriodId"
        :options="pricingOptions"
        :used="usedLineKeys"
        :can-reveal-disabled="canRevealDisabled"
        @pick="addPricingOption"
      />

      <OaTable
        v-if="view && (!isLegacyMulti || editingPeriodId)"
        v-model:page="page"
        v-model:page-size="pageSize"
        :cap="false"
        min-width="min-w-[1630px]"
        :cols="cols"
        :rows="rows"
        :row-key="(r: TableRow) => r.key"
        :row-class="rowClassOf"
        :empty-text="loading ? '加载中…' : '暂无客户侧计价行'"
      >
        <template #cell-stage="{ row }">
          <div
            v-if="row.customer"
            class="flex flex-wrap items-center justify-between gap-1.5"
          >
            <span class="font-semibold text-ink">{{ row.customer.customerStageName || '—' }}</span>
            <span
              v-if="!isGross"
              class="flex shrink-0 items-center gap-1"
            >
              <SettleCustomerExecToggle
                v-if="hasExecRows(row.customer)"
                :expanded="isExecExpanded(row.customer)"
                @toggle="toggleExec(row.customer)"
              />
              <button
                type="button"
                class="btn xs shrink-0"
                @click="addSplitLine(row.customer)"
              >
                同项加一行
              </button>
            </span>
          </div>
          <span
            v-else-if="row.supplier"
            class="inline-block pl-6"
          >{{ row.supplier.stage || '—' }}</span>
          <span
            v-else-if="row.kind === 'detail' && row.detail"
            class="inline-block pl-6"
          >{{ row.detail.stage || '—' }}</span>
          <span
            v-else
            class="text-ink-2"
          >未匹配计价行</span>
        </template>
        <template #cell-qty="{ row }">
          <input
            v-if="row.customer && !isGross"
            class="inp h-9 w-full text-right text-[13px]"
            type="number"
            step="any"
            aria-label="数量"
            :value="drafts[row.customer.rowKey ?? '']?.qty ?? ''"
            @input="onQtyInput(row.customer, $event)"
          >
          <template v-else-if="row.customer">
            —
          </template>
          <template v-else-if="row.supplier">
            {{ decText(row.supplier.qty) }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-price="{ row }">
          <SettleCustomerPriceCell
            v-if="row.customer"
            :line="row.customer"
            :gross="isGross"
            :value="drafts[row.customer.rowKey ?? '']?.ar ?? ''"
            :changes="priceChanges[row.customer.customerPricingId ?? ''] ?? []"
            @input="onArInput(row.customer, $event)"
          />
          <template v-else-if="row.supplier">
            {{ row.supplier.price === '' ? '—' : decText(row.supplier.price) }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-coef="{ row }">
          <input
            v-if="row.kind === 'customer' && row.customer && !isGross"
            class="inp h-9 w-full text-right text-[13px]"
            type="number"
            min="0"
            max="100"
            step="1"
            aria-label="系数"
            placeholder="100"
            :value="drafts[row.customer.rowKey ?? '']?.coef ?? ''"
            @input="onCoefInput(row.customer, $event)"
          >
          <template v-else-if="row.supplier">
            {{ row.supplier.coef == null || row.supplier.coef === '' ? '100' : row.supplier.coef }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-bonus="{ row }">
          <input
            v-if="row.kind === 'customer' && row.customer && !isGross"
            class="inp h-9 w-full text-right text-[13px]"
            type="number"
            step="0.01"
            aria-label="奖惩金额"
            placeholder="0（罚填负数）"
            :value="drafts[row.customer.rowKey ?? '']?.bonus ?? ''"
            @input="onBonusInput(row.customer, $event)"
          >
          <template v-else-if="row.supplier">
            {{ money(row.supplier.bonus ?? 0) }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-remark="{ row }">
          <input
            v-if="row.customer && !isGross"
            class="inp h-9 w-full text-[13px]"
            maxlength="500"
            aria-label="备注"
            placeholder="选填"
            :value="drafts[row.customer.rowKey ?? '']?.remark ?? ''"
            @input="onRemarkInput(row.customer, $event)"
          >
          <template v-else>
            —
          </template>
        </template>
        <template #foot>
          <tr
            v-if="view"
            class="oa-customer-foot border-t-2 border-line font-bold text-ink"
          >
            <td
              v-for="c in footCells"
              :key="c.key"
              :class="[c.num ? 'num' : '']"
            >
              {{ c.text }}
            </td>
          </tr>
        </template>
      </OaTable>
    </div>

    <ConfirmBox
      v-if="confirmOpen"
      :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
      title="放弃未保存的修改？"
      :consequence="confirmConsequence"
      cancel-text="继续编辑"
      :ok-text="confirmOkText"
      @close="cancelConfirm"
      @ok="confirmDiscard"
    />

    <template #footer>
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="btn"
          @click="requestExit"
        >
          返回
        </button>
        <span class="flex-1" />
        <button
          type="button"
          class="btn"
          @click="closeDetail"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy || loading || !view || (isLegacyMulti && !editingPeriodId)"
          @click="save()"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>

  <SettleCustomerApprovalStack
    v-model:reject-note="rejectNote"
    :approval-open="approvalOpen"
    :apply-row="applyRow"
    :apply-rows="applyRows"
    :pass-target="passTarget"
    :pass-err="passErr"
    :reject-target="rejectTarget"
    :reject-msg="rejectMsg"
    :withdraw-ask="withdrawAsk"
    :init-open="initOpen"
    :init-row="initRow"
    :project="props.project"
    :saving="saving"
    @close-approval="approvalOpen = false"
    @pass="startPass"
    @reject="startReject"
    @force-return="startReject"
    @withdraw="askWithdraw"
    @edit="openResubmit"
    @close-pass="passId = ''"
    @ok-pass="confirmPass"
    @close-reject="rejectId = ''"
    @confirm-reject="confirmReject"
    @close-withdraw="withdrawAsk = null"
    @confirm-withdraw="confirmWithdraw"
    @close-init="closeInit"
    @resubmit-saved="onResubmitSaved"
  />
</template>
<style scoped>
/* 数字输入框去浏览器上下微调钮 (照 OaEditableCell 先例); 键盘上下键行为不动 */
.inp[type='number']::-webkit-inner-spin-button,
.inp[type='number']::-webkit-outer-spin-button {
  -webkit-appearance: none;
  margin: 0;
}
.inp[type='number'] { appearance: textfield; }
</style>