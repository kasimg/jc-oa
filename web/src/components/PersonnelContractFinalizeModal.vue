<script setup lang="ts">
// 办结弹窗 (单份与批量共用) — 照 coding-write-modal 钦定模板
// 办结只记办结日期, 不改合同状态; 仅执行中 / 未执行可办结, 状态不符由后端 CTR-1012 原句拒。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { finalizeContracts, type ContractRow } from '@/data/personnelContract'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 要办结的合同 (单行动作与批量动作共用) */
  rows: ContractRow[]
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const finalizeDate = ref('')
const { isDirty } = useFormDirty(() => ({ finalizeDate: finalizeDate.value }), open)

const ids = computed(() => props.rows.map((r) => r.id))
const summary = computed(() => {
  const names = props.rows.map((r) => `${r.empName}（${r.contractNo}）`)
  return names.length <= 3 ? names.join('、') : `${names.slice(0, 3).join('、')} 等 ${names.length} 份`
})

watch(open, (v) => {
  if (v) finalizeDate.value = todayText()
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  if (await submitWithToast(() => finalizeContracts(ids.value, finalizeDate.value), '合同已办结')) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    title="办结合同"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      将为 {{ summary }} 记录办结日期。
    </template>
    <OaModalCard>
      <OaFormField
        label="办结日期"
        required
      >
        <OaDateField
          v-model="finalizeDate"
          class="h-9 w-full text-[13px]"
        />
      </OaFormField>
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
          :disabled="busy"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认办结' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
