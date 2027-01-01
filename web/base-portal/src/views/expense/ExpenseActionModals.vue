<script setup lang="ts">
// 基地门户支出与经营台账公共 Preset 1 居中弹窗：
// 1. 「发起支出审批」：仅开放除「自营工资支出」外的 9 项固定分类（含「常规工资支出」），无自定义审批链/分类入口
// 2. 「+ 第二条线微调」：开放全部 10 项固定分类，按「基地 × 归属月 × 支出分类」追加带符号金额与必填原因
import { computed, reactive, ref, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { toast } from '@/stores/toast'
import {
  ADJUSTMENT_ALLOWED_CATEGORIES,
  APPROVAL_ALLOWED_CATEGORIES,
  validateAdjustmentDraft,
  validateExpenseApprovalSubmit,
} from './expenseModel'
import {
  createPortalOperatingAdjustment,
  submitPortalExpenseApproval,
} from './expenseApi'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

const props = defineProps<{
  baseId: string
  baseName: string
  defaultMonth: string
  approvalOpen: boolean
  adjustmentOpen: boolean
}>()

const emit = defineEmits<{
  'update:approvalOpen': [value: boolean]
  'update:adjustmentOpen': [value: boolean]
  submitted: []
}>()

const approvalBusy = ref(false)
const approvalError = ref('')
const approvalForm = reactive({
  categoryName: APPROVAL_ALLOWED_CATEGORIES[0] ?? '常规工资支出',
  amount: '',
  occurredOn: '',
  attributionMonth: '',
  reason: '',
  payerEntity: '',
  payeeName: '',
  payeeBank: '',
  payeeAccount: '',
})

const adjustmentBusy = ref(false)
const adjustmentError = ref('')
const adjustmentForm = reactive({
  attributionMonth: '',
  categoryName: ADJUSTMENT_ALLOWED_CATEGORIES[0] ?? '自营工资支出',
  amount: '',
  reason: '',
})

const approvalDirty = computed(() =>
  Boolean(
    approvalForm.amount.trim()
    || approvalForm.reason.trim()
    || approvalForm.payeeName.trim(),
  ),
)

const adjustmentDirty = computed(() =>
  Boolean(adjustmentForm.amount.trim() || adjustmentForm.reason.trim()),
)

function todayIso(): string {
  const d = new Date()
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

watch(
  () => props.approvalOpen,
  (open) => {
    if (!open) return
    approvalError.value = ''
    approvalForm.categoryName = APPROVAL_ALLOWED_CATEGORIES[0] ?? '常规工资支出'
    approvalForm.amount = ''
    approvalForm.occurredOn = todayIso()
    approvalForm.attributionMonth = props.defaultMonth
    approvalForm.reason = ''
    approvalForm.payerEntity = ''
    approvalForm.payeeName = ''
    approvalForm.payeeBank = ''
    approvalForm.payeeAccount = ''
  },
)

watch(
  () => props.adjustmentOpen,
  (open) => {
    if (!open) return
    adjustmentError.value = ''
    adjustmentForm.attributionMonth = props.defaultMonth
    adjustmentForm.categoryName = ADJUSTMENT_ALLOWED_CATEGORIES[0] ?? '自营工资支出'
    adjustmentForm.amount = ''
    adjustmentForm.reason = ''
  },
)

async function handleApprovalSubmit(): Promise<void> {
  if (approvalBusy.value) return
  approvalError.value = ''
  const draft = {
    baseId: props.baseId,
    categoryName: approvalForm.categoryName,
    amount: approvalForm.amount,
    occurredOn: approvalForm.occurredOn,
    attributionMonth: approvalForm.attributionMonth,
    reason: approvalForm.reason,
    payerEntity: approvalForm.payerEntity,
    payeeName: approvalForm.payeeName,
    payeeBank: approvalForm.payeeBank,
    payeeAccount: approvalForm.payeeAccount,
  }
  const checked = validateExpenseApprovalSubmit(draft)
  if (!checked.ok) {
    approvalError.value = checked.errors[0] ?? '请检查表单填写'
    return
  }
  approvalBusy.value = true
  try {
    await submitPortalExpenseApproval(draft)
    toast('已发起基地支出审批')
    emit('update:approvalOpen', false)
    emit('submitted')
  } catch (err) {
    approvalError.value = err instanceof Error ? err.message : '发起支出审批失败'
  } finally {
    approvalBusy.value = false
  }
}

async function handleAdjustmentSubmit(): Promise<void> {
  if (adjustmentBusy.value) return
  adjustmentError.value = ''
  const draft = {
    baseId: props.baseId,
    attributionMonth: adjustmentForm.attributionMonth,
    categoryName: adjustmentForm.categoryName,
    amount: adjustmentForm.amount,
    reason: adjustmentForm.reason,
  }
  const checked = validateAdjustmentDraft(draft)
  if (!checked.ok) {
    adjustmentError.value = checked.errors[0] ?? '请检查微调表单填写'
    return
  }
  adjustmentBusy.value = true
  try {
    await createPortalOperatingAdjustment(draft)
    toast('已追加第二条线经营微调（不改写原审批/实付值）')
    emit('update:adjustmentOpen', false)
    emit('submitted')
  } catch (err) {
    adjustmentError.value = err instanceof Error ? err.message : '追加微调失败'
  } finally {
    adjustmentBusy.value = false
  }
}
</script>

<template>
  <!-- 发起支出审批（仅 9 项可选，严格排除自营工资支出；无自定义审批链或分类入口） -->
  <Drawer
    :open="approvalOpen"
    title="发起支出审批"
    size="md"
    :dirty="approvalDirty"
    :busy="approvalBusy"
    @close="emit('update:approvalOpen', false)"
  >
    <div class="space-y-4">
      <OaModalCard
        tone="section"
        title="审批基本信息"
        desc="仅支持除「自营工资支出」外的其余 9 项固定分类（含「常规工资支出」）。「自营工资支出」由月度计薪单/发薪批自动归集，禁止手动发起。"
      >
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField label="所属基地">
            <input
              type="text"
              class="h-9 w-full rounded border border-line bg-panel-2 px-3 text-[13px] text-ink-2"
              :value="baseName || baseId"
              disabled
            >
          </OaFormField>

          <OaFormField
            label="支出分类（9项可选）"
            required
          >
            <OaSelect
              :model-value="approvalForm.categoryName"
              size="md"
              :options="APPROVAL_ALLOWED_CATEGORIES.map(cat => ({ v: cat, t: cat }))"
              placeholder="请选择分类"
              @update:model-value="(v) => { approvalForm.categoryName = v as never }"
            />
          </OaFormField>

          <OaFormField
            label="归属月"
            required
          >
            <OaDateField
              v-model="approvalForm.attributionMonth"
              kind="month"
              class="h-9 w-full"
            />
          </OaFormField>

          <OaFormField
            label="发生日期"
            required
          >
            <OaDateField
              v-model="approvalForm.occurredOn"
              kind="date"
              class="h-9 w-full"
            />
          </OaFormField>

          <OaFormField
            label="审批金额（元）"
            required
          >
            <input
              v-model="approvalForm.amount"
              type="number"
              min="0.01"
              step="0.01"
              placeholder="必须大于 0"
              class="h-9 w-full rounded border border-line bg-bg px-3 font-mono text-[13px] text-ink focus:border-accent focus:outline-none"
            >
          </OaFormField>

          <OaFormField label="付款主体">
            <input
              v-model="approvalForm.payerEntity"
              type="text"
              placeholder="选填"
              class="h-9 w-full rounded border border-line bg-bg px-3 text-[13px] text-ink focus:border-accent focus:outline-none"
            >
          </OaFormField>
        </div>

        <div class="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField label="收款方">
            <input
              v-model="approvalForm.payeeName"
              type="text"
              placeholder="选填"
              class="h-9 w-full rounded border border-line bg-bg px-3 text-[13px] text-ink focus:border-accent focus:outline-none"
            >
          </OaFormField>
          <OaFormField label="收款银行">
            <input
              v-model="approvalForm.payeeBank"
              type="text"
              placeholder="选填"
              class="h-9 w-full rounded border border-line bg-bg px-3 text-[13px] text-ink focus:border-accent focus:outline-none"
            >
          </OaFormField>
        </div>

        <div class="mt-3">
          <OaFormField
            label="支出事由"
            required
          >
            <textarea
              v-model="approvalForm.reason"
              rows="3"
              placeholder="请填写本次支出具体事由与依据"
              class="w-full rounded border border-line bg-bg px-3 py-2 text-[13px] text-ink focus:border-accent focus:outline-none"
            />
          </OaFormField>
        </div>
      </OaModalCard>

      <div
        v-if="approvalError"
        class="rounded border border-bad/40 bg-bad/5 px-3 py-2 text-[12.5px] text-bad"
      >
        {{ approvalError }}
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          type="button"
          class="h-9 rounded border border-line bg-bg px-4 text-[13px] text-ink-2 hover:bg-panel-2"
          :disabled="approvalBusy"
          @click="emit('update:approvalOpen', false)"
        >
          取消
        </button>
        <button
          type="button"
          class="h-9 rounded bg-accent px-4 text-[13px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
          :disabled="approvalBusy"
          @click="handleApprovalSubmit"
        >
          {{ approvalBusy ? '提交中…' : '提交支出审批' }}
        </button>
      </div>
    </template>
  </Drawer>

  <!-- + 第二条线微调（全部 10 项可选，追加带符号金额与必填原因，严禁改写原单审批/实付） -->
  <Drawer
    :open="adjustmentOpen"
    title="+ 第二条线微调"
    size="md"
    :dirty="adjustmentDirty"
    :busy="adjustmentBusy"
    @close="emit('update:adjustmentOpen', false)"
  >
    <div class="space-y-4">
      <OaModalCard
        tone="accent"
        title="经营口径微调（Append-Only）"
        desc="按「基地 × 归属月 × 支出分类」追加带正/负符号金额与必填原因。微调仅进入经营最终统计口径，绝不改写财务审批原值或实付流水。"
      >
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField label="所属基地">
            <input
              type="text"
              class="h-9 w-full rounded border border-line bg-panel-2 px-3 text-[13px] text-ink-2"
              :value="baseName || baseId"
              disabled
            >
          </OaFormField>

          <OaFormField
            label="归属月"
            required
          >
            <OaDateField
              v-model="adjustmentForm.attributionMonth"
              kind="month"
              class="h-9 w-full"
            />
          </OaFormField>

          <OaFormField
            label="支出分类（全部10项）"
            required
          >
            <OaSelect
              :model-value="adjustmentForm.categoryName"
              size="md"
              :options="ADJUSTMENT_ALLOWED_CATEGORIES.map(cat => ({ v: cat, t: cat }))"
              placeholder="请选择分类"
              @update:model-value="(v) => { adjustmentForm.categoryName = v as never }"
            />
          </OaFormField>

          <OaFormField
            label="微调金额（± 非 0）"
            required
          >
            <input
              v-model="adjustmentForm.amount"
              type="number"
              step="0.01"
              placeholder="如 +500 或 -320.50"
              class="h-9 w-full rounded border border-line bg-bg px-3 font-mono text-[13px] text-ink focus:border-accent focus:outline-none"
            >
          </OaFormField>
        </div>

        <div class="mt-3">
          <OaFormField
            label="调整原因（必填留痕）"
            required
          >
            <textarea
              v-model="adjustmentForm.reason"
              rows="3"
              placeholder="请明确说明本次经营口径微调原因、分摊依据与影响范围"
              class="w-full rounded border border-line bg-bg px-3 py-2 text-[13px] text-ink focus:border-accent focus:outline-none"
            />
          </OaFormField>
        </div>
      </OaModalCard>

      <div
        v-if="adjustmentError"
        class="rounded border border-bad/40 bg-bad/5 px-3 py-2 text-[12.5px] text-bad"
      >
        {{ adjustmentError }}
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          type="button"
          class="h-9 rounded border border-line bg-bg px-4 text-[13px] text-ink-2 hover:bg-panel-2"
          :disabled="adjustmentBusy"
          @click="emit('update:adjustmentOpen', false)"
        >
          取消
        </button>
        <button
          type="button"
          class="h-9 rounded bg-accent px-4 text-[13px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
          :disabled="adjustmentBusy"
          @click="handleAdjustmentSubmit"
        >
          {{ adjustmentBusy ? '写入中…' : '确认追加微调' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
