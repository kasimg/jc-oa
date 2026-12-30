<script setup lang="ts">
// 客户结算单月录入与更正宽弹窗 (工单 03; 叠层 SETTLE_CUSTOMER_DETAIL_Z):
// 升级为 SettleWideModal 居中宽弹窗, 顶栏左上角唯一「返回月份列表」入口 (底栏无重复返回),
// 彻底拆分为「上：纯客户侧录入表 (SettleCustomerEntryTableCard)」与「下：执行侧供应商应付对照卡 (SettleCustomerExecCard)」,
// 共享 9 列定宽骨架像素级垂直对齐; 录入方式分段切换置标题行右侧, 结算说明与更正原因内联底栏,
// 修改态「记录与更正信息」卡置底默认折叠。
import { computed, shallowRef, watch } from 'vue'
import { ArrowLeft, Plus, Save, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SettleCustomerApprovalStack from '@/components/SettleCustomerApprovalStack.vue'
import SettleCustomerEntryTableCard from '@/components/SettleCustomerEntryTableCard.vue'
import SettleCustomerExecCard from '@/components/SettleCustomerExecCard.vue'
import SettleCustomerLegacyPicker from '@/components/SettleCustomerLegacyPicker.vue'
import SettleCustomerPeriodField from '@/components/SettleCustomerPeriodField.vue'
import SettleCustomerPricingPicker from '@/components/SettleCustomerPricingPicker.vue'
import SettleCustomerRecordPanel from '@/components/SettleCustomerRecordPanel.vue'
import SettleWideModal from '@/components/SettleWideModal.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useSettleCustomerApproval } from '@/components/useSettleCustomerApproval'
import { useSettleCustomerLineEditor } from '@/components/useSettleCustomerLineEditor'
import { useSettleCustomerPeriodEditor } from '@/components/useSettleCustomerPeriodEditor'
import { useSettleCustomerTable } from '@/components/useSettleCustomerTable'
import {
  customerDiff,
  customerMonthTotal,
  round2,
  SETTLE_CUSTOMER_CONFIRM_Z,
  SETTLE_CUSTOMER_DETAIL_Z,
} from '@/biz/settleCustomer'
import type { Project } from '@/data/projects'
import { money } from '@/utils/format'

const props = defineProps<{ project: Project | null; month: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const {
  lines, drafts, setLines, onArInput, onQtyInput, onCoefInput, onBonusInput, onRemarkInput,
  addSplitLine, addPricingLine, activeLines,
} = useSettleCustomerLineEditor()

/** 放弃修改确认框 (关闭 / 切换记录); 模式空 = 未弹 */
const confirmOpen = shallowRef(false)
const confirmMode = shallowRef<'' | 'close' | 'drawer-close' | 'record' | 'back'>('')
const pendingRecordId = shallowRef('')
const pricingPickerOpen = shallowRef(false)
const execExpanded = shallowRef(true)
const priceHintOpenCount = shallowRef(0)

const {
  activeMonth, view, priceChanges, loading, busy, loadErr, formErr,
  editingPeriodId, periodStart, periodEnd, periodReason, periodMode, periodGross, periodRemark,
  isGross, isLegacyMulti, savedMonthTotal, selectedPeriod, grossTotal,
  load, refreshExec, loadRecord, resetToChooser, resetEditorState, save,
} = useSettleCustomerPeriodEditor({
  project: () => props.project,
  lines,
  drafts,
  setLines,
  activeLines,
  onLoaded: (v) => { execExpanded.value = Boolean(v.apply) },
  onCaptured: () => capture(),
  onSaved: () => {
    open.value = false
    emit('saved')
  },
})

const detailTitle = computed(() => {
  const verb = view.value ? (view.value.exists ? '修改' : '录入') : ''
  return `${verb}客户结算 · ${activeMonth.value}`
})
const confirmConsequence = computed(() => {
  if (confirmMode.value === 'record' || confirmMode.value === 'back') return '切换记录后本次填写的内容将丢失。'
  return '返回后本次填写的内容将丢失。'
})
const confirmOkText = computed(() => (confirmMode.value === 'drawer-close' ? '放弃并关闭' : '放弃改动'))
const canRevealDisabled = computed(() => !!editingPeriodId.value)
const pricingOptions = computed(() => view.value?.pricingOptions ?? [])
const usedLineKeys = computed(() => lines.value.map((l) => String(l.customerPricingId ?? '').trim() || l.pricingKey))
const { isDirty, capture } = useFormDirty(
  () => ({
    periodId: editingPeriodId.value,
    lines: lines.value,
    drafts: drafts.value,
    periodStart: periodStart.value,
    periodEnd: periodEnd.value,
    periodReason: periodReason.value,
    periodMode: periodMode.value,
    periodGross: periodGross.value,
    periodRemark: periodRemark.value,
  }),
  open,
)
const dirtyNow = computed(() => isDirty())
const projectName = computed(() => view.value?.projectName || props.project?.name || '')
const hasApply = computed(() => !!view.value?.apply)
const customerEntered = computed(() => view.value?.exists === true)

const {
  customerCols, totals, execRows, execCols, execTotals,
} = useSettleCustomerTable({
  view, lines, customerEntered, gross: isGross, period: selectedPeriod,
})
const total = computed(() => (isGross.value ? grossTotal.value : totals.value.final))
const bonusText = computed(() => `${totals.value.bonus > 0 ? '+' : ''}${money(totals.value.bonus)}`)
const supplierTotal = computed(() => round2(Number(view.value?.supplierTotal) || 0))
const pendingTotal = computed(() => round2(Number(view.value?.pendingTotal) || 0))
const totalDiff = computed(() => (customerEntered.value
  ? customerDiff(customerMonthTotal(view.value?.total, view.value?.periods, editingPeriodId.value, total.value), supplierTotal.value)
  : null))
const diffText = computed(() => (totalDiff.value === null ? '' : `${totalDiff.value > 0 ? '+' : ''}${money(totalDiff.value)}`))

watch(isGross, (v) => {
  if (v) pricingPickerOpen.value = false
})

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

const hasUpperOverlay = computed(() => (
  approvalOpen.value
  || Boolean(passTarget.value)
  || Boolean(rejectTarget.value)
  || Boolean(withdrawAsk.value)
  || initOpen.value
  || confirmOpen.value
  || priceHintOpenCount.value > 0
))

function onHintOpenChange(isOpen: boolean): void {
  priceHintOpenCount.value = Math.max(0, priceHintOpenCount.value + (isOpen ? 1 : -1))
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
  confirmOpen.value = false
  confirmMode.value = ''
  pendingRecordId.value = ''
  pricingPickerOpen.value = false
  execExpanded.value = true
  priceHintOpenCount.value = 0
  resetEditorState(props.month || '')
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
  if (busy.value || hasUpperOverlay.value) return
  if (isDirty()) {
    confirmMode.value = 'close'
    confirmOpen.value = true
    return
  }
  closeDetail()
}

/** 宽弹窗壳遮罩/×/Esc 关闭接管: 存在更上层弹层时拦截不抢关, 其余走统一判脏确认 */
function requestDrawerClose(): void {
  if (busy.value || hasUpperOverlay.value) return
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
</script>

<template>
  <SettleWideModal
    v-model:open="open"
    :title="detailTitle"
    :z-index="SETTLE_CUSTOMER_DETAIL_Z"
    :dirty="isDirty"
    :busy="busy"
    :before-close="requestDrawerClose"
    @close="closeDetail"
  >
    <!-- 1. 极简顶栏: 左上唯一「返回月份列表」入口 + 面包屑 -->
    <template #nav>
      <button
        type="button"
        class="inline-flex items-center gap-1 rounded-[8px] border border-line-2 bg-bg px-2.5 py-1 text-[12px] font-medium text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink disabled:cursor-not-allowed disabled:opacity-40"
        :disabled="busy"
        @click="requestExit"
      >
        <ArrowLeft
          class="h-3.5 w-3.5"
          aria-hidden="true"
        />
        <span>返回月份列表</span>
      </button>
    </template>

    <template #crumb>
      <span>客户结算</span>
      <span>/</span>
      <span>{{ projectName || '项目' }}</span>
      <span>/</span>
      <b class="font-mono text-[12.5px] text-ink">{{ activeMonth }}</b>
    </template>

    <!-- 2. 紧凑标题行: 左(归属月/项数/徽标/项目名/期间), 右(录入方式分段切换 + 原地总额框 + 添加计价项) -->
    <div class="flex flex-wrap items-start justify-between gap-3">
      <div class="flex flex-col gap-1">
        <div class="flex flex-wrap items-center gap-2">
          <span class="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-[7px] bg-accent-soft text-[12px] font-extrabold text-accent">客</span>
          <h2 class="text-[17px] font-bold tracking-[-0.01em] text-ink">
            {{ detailTitle }}
          </h2>
          <span
            v-if="view && !isGross && (!isLegacyMulti || editingPeriodId)"
            class="rounded-full bg-accent-soft px-2.5 py-0.5 text-[11.5px] font-semibold text-accent"
          >{{ lines.length }} 项</span>
          <span
            v-if="view"
            class="badge"
            :class="view.exists ? 'warn' : ''"
          >{{ view.exists ? '修改' : '录入' }}</span>
        </div>
        <div class="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[12px] text-ink-3">
          <span>{{ projectName }}</span>
          <template v-if="view && (!isLegacyMulti || editingPeriodId)">
            <span class="text-line-2">|</span>
            <SettleCustomerPeriodField
              :key="`${activeMonth}:${editingPeriodId}:${view.periods?.length ?? 0}`"
              v-model:start-on="periodStart"
              v-model:end-on="periodEnd"
              :month="activeMonth"
              :cycle="view.customerCycle ?? null"
              :existing="selectedPeriod"
            />
          </template>
        </div>
      </div>

      <div
        v-if="view && (!isLegacyMulti || editingPeriodId)"
        class="flex flex-wrap items-center gap-2 print:hidden"
      >
        <div
          class="inline-flex items-center overflow-hidden rounded-[8px] border border-line-2 bg-bg p-0.5"
          role="group"
          aria-label="录入方式"
        >
          <button
            type="button"
            class="rounded-[6px] px-2.5 py-1 text-[12px] font-semibold transition-colors"
            :class="!isGross ? 'bg-accent-soft text-accent' : 'text-ink-2 hover:text-ink'"
            @click="periodMode = 'detail'"
          >
            按明细
          </button>
          <button
            type="button"
            class="rounded-[6px] px-2.5 py-1 text-[12px] font-semibold transition-colors"
            :class="isGross ? 'bg-accent-soft text-accent' : 'text-ink-2 hover:text-ink'"
            @click="periodMode = 'gross'"
          >
            含税总额
          </button>
        </div>

        <input
          v-if="isGross"
          v-model="periodGross"
          class="inp h-8 w-[160px] text-right font-mono text-[13px] tabular-nums"
          type="number"
          step="0.01"
          min="0"
          placeholder="客户确认金额"
          aria-label="含税总额"
        >

        <button
          v-if="!isGross"
          type="button"
          class="btn sm"
          @click="pricingPickerOpen = !pricingPickerOpen"
        >
          <Plus
            class="h-3.5 w-3.5"
            aria-hidden="true"
          /> 添加计价项
        </button>
      </div>
    </div>

    <!-- 添加计价项候选区（点击标题行按钮原地展开） -->
    <SettleCustomerPricingPicker
      v-if="view && !isGross && (!isLegacyMulti || editingPeriodId)"
      :key="editingPeriodId"
      v-model:open="pricingPickerOpen"
      :options="pricingOptions"
      :used="usedLineKeys"
      :can-reveal-disabled="canRevealDisabled"
      @pick="addPricingOption"
    />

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

    <!-- 存量同月多笔选择器 -->
    <SettleCustomerLegacyPicker
      v-if="isLegacyMulti"
      :periods="view?.periods ?? []"
      :editing-id="editingPeriodId"
      @select="choosePeriod"
      @back="backToChooser"
    />

    <!-- 3. 上表: 纯客户侧应收录入表 (9 列定宽 + 第 10 列 36px 纯图标 + 钮; 含税总额态保留 9 列骨架) -->
    <SettleCustomerEntryTableCard
      v-if="view && (!isLegacyMulti || editingPeriodId)"
      :cols="customerCols"
      :rows="lines"
      :drafts="drafts"
      :price-changes="priceChanges"
      :gross="isGross"
      :loading="loading"
      :totals="totals"
      :total="total"
      @qty-input="onQtyInput"
      @ar-input="onArInput"
      @coef-input="onCoefInput"
      @bonus-input="onBonusInput"
      @remark-input="onRemarkInput"
      @add-split="addSplitLine"
      @hint-open-change="onHintOpenChange"
    />

    <!-- 4. 下表: 执行侧供应商应付对照卡 (有申请默认展开可收起, 无申请收为单行提示) -->
    <SettleCustomerExecCard
      v-if="view"
      v-model:expanded="execExpanded"
      :apply="view.apply"
      :cols="execCols"
      :rows="execRows"
      :exec-totals="execTotals"
      :supplier-total="supplierTotal"
      :pending-total="pendingTotal"
      :total-diff="totalDiff"
      :show-approval-btn="showApprovalBtn"
      @approve="approvalOpen = true"
    />

    <!-- 5. 底部: 修改态记录与更正信息卡 (默认折叠为单行摘要条) -->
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

    <!-- 6. 固定底栏: 结算说明 + 修改态更正原因 + 取消/保存 (无重复返回) -->
    <template #footer>
      <template v-if="view && (!isLegacyMulti || editingPeriodId)">
        <input
          v-model="periodRemark"
          type="text"
          maxlength="500"
          aria-label="结算说明"
          placeholder="结算说明（选填）"
          class="h-[36px] min-w-[200px] flex-1 rounded-[9px] border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none transition-colors focus:border-accent focus:ring-[3px] focus:ring-accent-soft"
          :disabled="busy"
        >
        <input
          v-if="editingPeriodId"
          v-model="periodReason"
          type="text"
          maxlength="200"
          aria-label="更正原因"
          placeholder="更正原因（改金额/日期/归属月必填）"
          class="h-[36px] min-w-[240px] flex-1 rounded-[9px] border bg-bg px-3 text-[12.5px] text-ink outline-none transition-colors focus:border-accent focus:ring-[3px] focus:ring-accent-soft"
          :class="formErr.includes('原因') ? 'border-down ring-[3px] ring-down-soft' : 'border-line-2'"
          :disabled="busy"
        >
      </template>

      <div class="ml-auto flex items-center gap-2">
        <button
          type="button"
          class="btn"
          :disabled="busy"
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

    <template #footer-hint>
      <div class="flex flex-wrap items-center gap-x-4 gap-y-0.5 text-ink-2">
        <span
          v-if="savedMonthTotal != null"
          class="font-semibold text-ink"
        >最终客户合计：<b>{{ money(savedMonthTotal) }}</b> 元</span>
        <span v-else-if="isGross">含税总额：<b class="font-semibold text-ink">{{ money(total) }}</b> 元</span>
        <template v-else-if="view">
          <span>客户金额：<b class="text-ink">{{ money(totals.amount) }}</b> 元</span>
          <span>×系数后：<b class="text-ink">{{ money(totals.scaled) }}</b> 元</span>
          <span>奖惩：<b class="text-ink">{{ bonusText }}</b> 元</span>
          <span class="font-semibold text-ink">最终客户合计：<b>{{ money(total) }}</b> 元</span>
        </template>
        <span
          v-else
          class="font-semibold text-ink"
        >客户合计：未结算</span>
        <template v-if="hasApply">
          <span>供应商合计：<b class="text-ink">{{ money(supplierTotal) }}</b> 元</span>
          <span v-if="pendingTotal > 0">待结算（审批中）：<b class="text-ink">{{ money(pendingTotal) }}</b> 元</span>
          <span v-if="totalDiff !== null">差额：<b class="text-ink">{{ diffText }}</b> 元</span>
          <span v-else>差额：—</span>
        </template>
      </div>
      <div class="flex flex-wrap items-center gap-x-3 gap-y-0.5">
        <span
          v-if="formErr"
          role="alert"
          class="font-semibold text-down"
        >{{ formErr }}</span>
        <span class="text-ink-3">快捷键：Esc 返回月份列表</span>
      </div>
    </template>

    <template #extra>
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
    </template>
  </SettleWideModal>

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
