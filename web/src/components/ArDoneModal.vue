<script setup lang="ts">
// 录入完成 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): 整理中→已录入, 进入回款跟踪
import { ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { arFinishEntry, type Receivable } from '@/data/receivables'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useDialogForm } from '@/composables/useDialogForm'

const props = defineProps<{ row: Receivable }>()
const emit = defineEmits<{ close: [], done: [] }>()

const fiInvoice = ref('')
const fiDue = ref('')
const { isDirty } = useFormDirty(() => ({
  fiInvoice: fiInvoice.value,
  fiDue: fiDue.value,
}), () => true)
const {
  err, saving, run: doFinish, reset,
} = useDialogForm({
  // 必填前置: 行内红字保留 + toast err; toast 出口落 useDialogForm 入参 (T4 口径, 照 ArSettleFileModal 先例)
  validate: () => {
    if (!fiInvoice.value.trim()) { toast('关联发票号必填', 'err'); return '关联发票号必填' }
    if (!fiDue.value) { toast('约定回款日必填', 'err'); return '约定回款日必填' }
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
  reset()
})
</script>

<template>
  <Drawer
    size="sm"
    title="录入完成"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="text-[12px] text-ink-3">
      {{ row.id }} · {{ custName(row) }} · {{ money(row.amount) }} 元
    </div>
    <div class="mt-4 grid grid-cols-2 gap-x-5 gap-y-4">
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          关联发票号<span class="text-down">*</span>
        </div>
        <input
          v-model="fiInvoice"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          约定回款日<span class="text-down">*</span>
        </div>
        <OaDateField
          v-model="fiDue"
          class="mt-1.5 h-9 w-full text-[13px]"
        />
      </div>
    </div>
    <div
      v-if="err"
      class="mt-2 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>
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
  </Drawer>
</template>
