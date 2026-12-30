<script setup lang="ts">
// 手工录入弹窗 (2026-10-14 自 views/bank/index.vue 抽出, A4 巨页拆分; 工单 03 迁入凭证栅格标杆):
// 表单与校验自包含, open 由父层页头按钮控制。
// 钦定样板 (仓根模板映射表引用): 写操作弹窗形状照此 —— Drawer 壳 + busy 守卫 + 提交只走 submitWithToast
// (配方 web/.agents/skills/coding-write-modal/SKILL.md; 禁组件内 try/catch 弹 toast)。
import { computed, reactive, shallowRef } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaVoucherGrid from '@/components/OaVoucherGrid.vue'
import OaVoucherCell from '@/components/OaVoucherCell.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaChoiceField, { type ChoiceOption } from '@/components/OaChoiceField.vue'
import OaNumberField from '@/components/OaNumberField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { BANK_ACCOUNTS, FLOW_DIRS, manualAddFlow, type ManualFlowInput } from '@/data/banks'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const manualForm = reactive<ManualFlowInput>({ date: todayText(), dir: FLOW_DIRS.expense, amount: 0, payer: '', account: '', summary: '' })
const errors = reactive<Record<'date' | 'amount' | 'account' | 'payer' | 'summary', string>>({
  date: '',
  amount: '',
  account: '',
  payer: '',
  summary: '',
})
function clearErrors(): void {
  errors.date = ''
  errors.amount = ''
  errors.account = ''
  errors.payer = ''
  errors.summary = ''
}
// 打开即重置: 上次填了一半取消关闭, 再点「手工录入」不得残留
useResetOnOpen(open, () => {
  Object.assign(manualForm, { date: todayText(), dir: FLOW_DIRS.expense, amount: 0, payer: '', account: '', summary: '' })
  clearErrors()
})
const { isDirty } = useFormDirty(manualForm, open)
// 收支方向固定两项用分段器区分语义色; 对公账户候选随台账活 (reactive), 空值走 placeholder
const dirOpts: ChoiceOption[] = [
  { v: FLOW_DIRS.expense, t: FLOW_DIRS.expense, tone: 'down' },
  { v: FLOW_DIRS.income, t: FLOW_DIRS.income, tone: 'up' },
]
const accountOpts = computed(() => BANK_ACCOUNTS.map((a) => ({ v: a.name, t: a.name })))
const busy = shallowRef(false)

function validate(): boolean {
  clearErrors()
  if (!manualForm.date) errors.date = '必填'
  if (!(manualForm.amount > 0)) errors.amount = '须大于 0'
  if (!manualForm.account) errors.account = '必选'
  if (!manualForm.payer.trim()) errors.payer = '必填'
  if (!manualForm.summary.trim()) errors.summary = '必填'
  return !errors.date && !errors.amount && !errors.account && !errors.payer && !errors.summary
}

async function saveManual(): Promise<void> {
  if (busy.value) return
  if (!validate()) return
  busy.value = true
  if (await submitWithToast(() => manualAddFlow({ ...manualForm }), '流水已录入')) open.value = false
  busy.value = false
}
</script>
<template>
  <Drawer
    :open="open"
    size="sm"
    title="手工录入一笔流水"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaVoucherGrid cols="2">
      <OaVoucherCell
        label="交易日期"
        required
        :error="errors.date"
      >
        <OaDateField
          v-model="manualForm.date"
          @update:model-value="errors.date = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="收支方向"
        required
      >
        <OaChoiceField
          v-model="manualForm.dir"
          layout="segmented"
          :options="dirOpts"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="金额"
        required
        :error="errors.amount"
      >
        <OaNumberField
          v-model="manualForm.amount"
          prefix="¥"
          suffix="元"
          :min="0"
          :step="0.01"
          @update:model-value="errors.amount = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="对公账户"
        required
        :error="errors.account"
      >
        <OaSelect
          v-model="manualForm.account"
          icon="search"
          :options="accountOpts"
          placeholder="请选择"
          @update:model-value="errors.account = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="对方户名"
        required
        span="2"
        mono
        :error="errors.payer"
      >
        <input
          v-model="manualForm.payer"
          class="inp"
          placeholder="打款 / 收款的对方户名"
          @input="errors.payer = ''"
        >
      </OaVoucherCell>
      <OaVoucherCell
        label="摘要"
        required
        span="2"
        :error="errors.summary"
      >
        <input
          v-model="manualForm.summary"
          class="inp"
          placeholder="银行回单上的摘要原文"
          @input="errors.summary = ''"
        >
      </OaVoucherCell>
    </OaVoucherGrid>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="saveManual"
        >
          <Plus class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '录入这笔' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
