<script setup lang="ts">
// 填写差异说明 (ticket 07): 待确认差异可补说明 → 异常进度转「处理中」; 说明记录原文, 写后回读最新行。
import { ref, watch } from 'vue'
import { MessageSquareText, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { explainReconDiff, type ReconInvoiceDiff } from '@/data/reconDiff'
import { moneyText } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = defineProps<{ diff: ReconInvoiceDiff | null }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [row: ReconInvoiceDiff] }>()

const note = ref('')
const noteErr = ref('')
const { isDirty } = useFormDirty(() => ({ note: note.value }), open)

const {
  err, saving, run: doSave, reset,
} = useDialogForm({
  validate: () => {
    noteErr.value = ''
    if (!props.diff) return '发票差异记录不存在'
    if (!note.value.trim()) {
      noteErr.value = '请填写差异说明'
      return '请填写差异说明'
    }
    return ''
  },
  act: () => {
    const row = props.diff
    if (!row) throw new Error('发票差异记录不存在')
    return explainReconDiff(row.invoiceId, note.value.trim())
  },
  after: (row) => {
    open.value = false
    toast(`发票 ${row.invoiceNo} 差异说明已保存，异常进度转为处理中`)
    emit('done', row)
  },
})

watch(open, (o) => {
  if (!o || !props.diff) return
  note.value = props.diff.explanation || ''
  noteErr.value = ''
  reset()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    :title="diff ? `填写差异说明 · ${diff.invoiceNo}` : '填写差异说明'"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    size="sm"
    @close="open = false"
  >
    <OaModalCard v-if="diff">
      <div class="space-y-3.5 text-[12.5px]">
        <div class="rounded-[8px] border border-line bg-page/60 px-3 py-2 text-ink-2">
          <div>关联结算含税合计 <b class="text-ink">{{ moneyText(diff.linkedAmount) }}</b> ／ 发票价税合计 <b class="text-ink">{{ moneyText(diff.invoiceAmount) }}</b></div>
          <div class="mt-1">
            差额 <b class="text-warn">{{ moneyText(diff.diffAmount) }}</b>
            <span class="ml-1">{{ diff.diffSide }}</span>
            <span class="ml-2 text-ink-3">核对依据 v{{ diff.basisVersion ?? 1 }}</span>
          </div>
        </div>
        <OaFormField
          label="差异说明"
          required
          :error="noteErr"
        >
          <OaTextarea
            v-model="note"
            aria-label="差异说明"
            placeholder="请说明差异原因、处理方式或补充依据（必填，记录到差异历史）"
          />
        </OaFormField>
      </div>
    </OaModalCard>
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
          :disabled="saving"
          @click="doSave"
        >
          <MessageSquareText class="h-3.5 w-3.5" /> 保存说明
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
