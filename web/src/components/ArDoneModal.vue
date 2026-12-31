<script setup lang="ts">
// 录入完成 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): 整理中→已录入, 进入回款跟踪
import { ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { arFinishEntry, type Receivable } from '@/data/receivables'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useDialogForm } from '@/composables/useDialogForm'

const props = defineProps<{ row: Receivable }>()
const emit = defineEmits<{ close: [], done: [] }>()

const fiInvoice = ref('')
const fiDue = ref('')
const fiInvoiceErr = ref('')
const fiDueErr = ref('')
const { isDirty } = useFormDirty(() => ({
  fiInvoice: fiInvoice.value,
  fiDue: fiDue.value,
}), () => true)
const {
  err, saving, run: doFinish, reset,
} = useDialogForm({
  validate: () => {
    fiInvoiceErr.value = ''
    fiDueErr.value = ''
    if (!fiInvoice.value.trim()) {
      fiInvoiceErr.value = '关联发票号必填'
      return '关联发票号必填'
    }
    if (!fiDue.value) {
      fiDueErr.value = '约定回款日必填'
      return '约定回款日必填'
    }
    return ''
  },
  act: async () => {
    const id = props.row.id // await 前先抓单号, 防止响应行重注后引用换指
    try {
      await arFinishEntry(id, fiInvoice.value.trim(), fiDue.value)
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
      throw e
    }
  },
  after: () => {
    toast('已录入完成，进入回款跟踪')
    emit('close')
    emit('done')
  },
})
function custName(r: { customerShort?: string }): string {
  return r.customerShort || '—' // B5 Q-C: 吃应收行内简称 (服务端解析), 禁拉客户主档拼
}
watch(() => props.row, (r) => {
  fiInvoice.value = r.invoice
  fiDue.value = r.due
  fiInvoiceErr.value = ''
  fiDueErr.value = ''
  reset()
})
</script>

<template>
  <Drawer
    size="sm"
    title="录入完成"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      <span>{{ row.id }} · {{ custName(row) }} · {{ money(row.amount) }} 元</span>
    </template>
    <OaModalCard>
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="关联发票号"
          required
          :error="fiInvoiceErr"
        >
          <input
            v-model="fiInvoice"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="约定回款日"
          required
          :error="fiDueErr"
        >
          <OaDateField
            v-model="fiDue"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="doFinish"
        >
          <Plus class="h-3.5 w-3.5" /> 录入完成
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
