<script setup lang="ts">
// 手工录入弹窗 (2026-10-14 自 views/bank/index.vue 抽出, A4 巨页拆分): 表单与校验自包含, open 由父层页头按钮控制。
// 钦定样板 (仓根模板映射表引用): 写操作弹窗形状照此 —— Drawer 壳 + busy 守卫 + 提交只走 submitWithToast
// (配方 web/.agents/skills/coding-write-modal/SKILL.md; 禁组件内 try/catch 弹 toast)。
import { computed, reactive, shallowRef } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { BANK_ACCOUNTS, FLOW_DIRS, manualAddFlow, type ManualFlowInput } from '@/data/banks'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const manualForm = reactive<ManualFlowInput>({ date: todayText(), dir: FLOW_DIRS.expense, amount: 0, payer: '', account: '', summary: '' })
// 打开即重置: 上次填了一半取消关闭, 再点「手工录入」不得残留
useResetOnOpen(open, () => Object.assign(manualForm, { date: todayText(), dir: FLOW_DIRS.expense, amount: 0, payer: '', account: '', summary: '' }))
const { isDirty } = useFormDirty(manualForm, open)
// 收支方向固定两项关搜索, 词面照原 select 且顺序不变; 对公账户候选随台账活 (reactive),
// 空值走 placeholder 不设空值槽 (原 disabled option「请选择」同语义, 落库仍存户名词面)
const dirOpts = [FLOW_DIRS.expense, FLOW_DIRS.income]
const accountOpts = computed(() => BANK_ACCOUNTS.map((a) => ({ v: a.name, t: a.name })))
const busy = shallowRef(false)
async function saveManual(): Promise<void> {
  if (busy.value) return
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
    <div class="mt-4 space-y-3.5">
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">交易日期<span class="text-down">*</span></label>
          <OaDateField
            v-model="manualForm.date"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">收支方向<span class="text-down">*</span></label>
          <OaSelect
            v-model="manualForm.dir"
            class="w-full"
            size="md"
            :options="dirOpts"
          />
        </div>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">金额（元）<span class="text-down">*</span></label>
          <input
            v-model.number="manualForm.amount"
            type="number"
            min="0"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">对公账户<span class="text-down">*</span></label>
          <OaSelect
            v-model="manualForm.account"
            class="w-full"
            size="md"
            :options="accountOpts"
            placeholder="请选择"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">对方户名<span class="text-down">*</span></label>
        <input
          v-model="manualForm.payer"
          class="inp h-9 w-full text-[13px]"
          placeholder="打款 / 收款的对方户名"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">摘要<span class="text-down">*</span></label>
        <input
          v-model="manualForm.summary"
          class="inp h-9 w-full text-[13px]"
          placeholder="银行回单上的摘要原文"
        >
      </div>
    </div>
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
