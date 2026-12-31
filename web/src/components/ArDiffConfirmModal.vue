<script setup lang="ts">
// 财务确认差异 (ticket 07): 只确认待确认差异且必须提交打开时的核对依据版本;
// 依据已变由服务端拒绝 (RCN-0003) — 弹窗留在原地显提示并通知父层重读最新内容, 不写状态也不生成确认快照。
import { ref, watch } from 'vue'
import { CheckCircle2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { confirmReconDiff, type ReconInvoiceDiff } from '@/data/reconDiff'
import { moneyText } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = defineProps<{ diff: ReconInvoiceDiff | null }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [row: ReconInvoiceDiff]; stale: [] }>()

const reason = ref('')
const reasonErr = ref('')
const conclusion = ref('接受差异')
const openedBasis = ref<number | null>(null)
const stale = ref(false)
const { isDirty } = useFormDirty(() => ({
  reason: reason.value, conclusion: conclusion.value,
}), open)

const {
  err, saving, run: doConfirm, reset,
} = useDialogForm({
  validate: () => {
    reasonErr.value = ''
    if (!props.diff) return '发票差异记录不存在'
    if (openedBasis.value == null) return '缺少核对依据版本，请重新打开确认'
    if (!reason.value.trim()) {
      reasonErr.value = '请填写差异确认原因'
      return '请填写差异确认原因'
    }
    return ''
  },
  act: async () => {
    const row = props.diff
    if (!row || openedBasis.value == null) throw new Error('发票差异记录不存在')
    try {
      return await confirmReconDiff(row.invoiceId, openedBasis.value,
        reason.value.trim(), conclusion.value.trim())
    } catch (e) {
      if (e instanceof Error && e.message.includes('核对依据已变化')) {
        stale.value = true
        emit('stale')
      }
      throw e
    }
  },
  after: (row) => {
    open.value = false
    toast(`已财务确认发票 ${row.invoiceNo} 的结算开票差异，确认快照已固化`)
    emit('done', row)
  },
})

watch(open, (o) => {
  if (!o || !props.diff) return
  reason.value = ''
  reasonErr.value = ''
  conclusion.value = props.diff.confirmedConclusion || '接受差异'
  openedBasis.value = props.diff.basisVersion
  stale.value = false
  reset()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    :title="diff ? `财务确认差异 · ${diff.invoiceNo}` : '财务确认差异'"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    size="sm"
    @close="open = false"
  >
    <OaModalCard v-if="diff">
      <div class="space-y-3.5 text-[12.5px]">
        <div class="rounded-[8px] border border-line bg-page/60 px-3 py-2 text-ink-2">
          <div>发票 <b class="text-ink">{{ diff.invoiceNo }}</b> · 项目 {{ diff.proj || '—' }}</div>
          <div class="mt-1">
            关联结算 <b class="text-ink">{{ moneyText(diff.linkedAmount) }}</b> ／ 发票 <b class="text-ink">{{ moneyText(diff.invoiceAmount) }}</b>
            ／ 差额 <b class="text-warn">{{ moneyText(diff.diffAmount) }}</b>
          </div>
          <div class="mt-1 text-ink-3">
            核对依据版本 v{{ openedBasis ?? '—' }}；确认只固化对账结论与快照，不改账、不核销、不解锁。
          </div>
        </div>
        <div
          v-if="stale"
          class="rounded-[8px] border border-warn/40 bg-warn-soft px-3 py-2 text-warn"
        >
          核对依据已变化，当前弹窗展示的不是最新内容。
        </div>
        <OaFormField
          label="确认原因"
          required
          :error="reasonErr"
        >
          <input
            v-model="reason"
            aria-label="差异确认原因"
            placeholder="请填写确认原因（必填，写入确认快照与业务时间线）"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="确认结论">
          <input
            v-model="conclusion"
            aria-label="差异确认结论"
            placeholder="默认：接受差异"
            class="inp h-9 w-full text-[13px]"
          >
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
          :disabled="saving || stale"
          @click="doConfirm"
        >
          <CheckCircle2 class="h-3.5 w-3.5" /> 确认差异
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
