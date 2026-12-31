<script setup lang="ts">
// 记录催收 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): 只记流水不改状态, dunning+1 留痕
import { ref, watch } from 'vue'
import { Bell, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  arDunning,
  type Receivable,
} from '@/data/receivables';
import { AR_DUN_WAYS } from '@/biz/state-texts.gen';
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useDialogForm } from '@/composables/useDialogForm'
import { useFormDirty } from '@/composables/useFormDirty'

const props = defineProps<{ row: Receivable }>()
const emit = defineEmits<{ close: [], done: [] }>()

const dnWay = ref('电话')
const dnNote = ref('')
const dnNoteErr = ref('')
const { isDirty } = useFormDirty(() => ({
  dnWay: dnWay.value,
  dnNote: dnNote.value,
}), () => true)
const {
  err, saving, run: doDun, reset,
} = useDialogForm({
  validate: () => {
    dnNoteErr.value = ''
    if (!dnNote.value.trim()) {
      dnNoteErr.value = '催收记录必填'
      return '催收记录必填'
    }
    return ''
  },
  act: async () => {
    const id = props.row.id // await 前先抓单号, 防止响应行重注后引用换指
    try {
      await arDunning(id, dnWay.value, dnNote.value.trim())
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
      throw e
    }
  },
  after: () => {
    toast('催收记录已留痕')
    emit('close')
    emit('done')
  },
})
function custName(r: { customerShort?: string }): string {
  return r.customerShort || '—' // B5 Q-C: 吃应收行内简称 (服务端解析), 禁拉客户主档拼
}
watch(() => props.row, () => {
  dnWay.value = '电话'
  dnNote.value = ''
  dnNoteErr.value = ''
  reset()
})
</script>

<template>
  <Drawer
    size="sm"
    title="记录催收"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      <span class="font-mono">{{ row.id }} · {{ custName(row) }}</span>
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <div class="grid grid-cols-3 gap-2 text-center">
          <div class="rounded-[8px] border border-line bg-page/60 px-2 py-2">
            <div class="text-[11px] text-ink-3">
              应收金额
            </div>
            <div class="mt-0.5 text-[13px] font-bold text-ink">
              {{ money(row.amount) }}
            </div>
          </div>
          <div class="rounded-[8px] border border-line bg-page/60 px-2 py-2">
            <div class="text-[11px] text-ink-3">
              约定回款日
            </div>
            <div class="mt-0.5 text-[13px] font-bold text-ink">
              {{ row.due || '—' }}
            </div>
          </div>
          <div class="rounded-[8px] border border-line bg-page/60 px-2 py-2">
            <div class="text-[11px] text-ink-3">
              已催收次数
            </div>
            <div class="mt-0.5 text-[13px] font-bold text-ink">
              {{ row.dunning }}
            </div>
          </div>
        </div>
        <OaFormField label="催收方式">
          <!-- 催收方式固定四项, 关搜索当纯点选下拉 -->
          <OaSelect
            v-model="dnWay"
            class="w-full"
            size="md"
            :options="AR_DUN_WAYS"
          />
        </OaFormField>
        <OaFormField
          label="催收记录"
          required
          :error="dnNoteErr"
        >
          <OaTextarea
            v-model="dnNote"
            placeholder="对方怎么说、答应什么时候付"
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
          @click="doDun"
        >
          <Bell class="h-3.5 w-3.5" /> 记录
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
