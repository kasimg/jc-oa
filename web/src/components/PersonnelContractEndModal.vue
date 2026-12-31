<script setup lang="ts">
// 解除 / 终止合同弹窗 (单份与批量共用) — 照 coding-write-modal 钦定模板
// 解除 = 双方提前解约 (状态 → 已解除); 终止 = 到期/法定情形结束 (状态 → 已终止);
// 日期须落在合同期间内, 越界由后端 CTR-1013 逐条拒, 本层不复写判定。
import { computed, reactive, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { removeContracts, terminateContracts, type ContractRow } from '@/data/personnelContract'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 动作类型: remove 解除 / terminate 终止 */
  mode: 'remove' | 'terminate'
  /** 要处理的合同 (单行动作与批量动作共用) */
  rows: ContractRow[]
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ date: '', remark: '' })
const { isDirty } = useFormDirty(form, open)

const action = computed(() => (props.mode === 'remove' ? '解除' : '终止'))
const title = computed(() => `${action.value}合同`)
const payload = computed(() => {
  const names = props.rows.map((r) => `${r.empName}（${r.contractNo}）`)
  return names.length <= 3 ? names.join('、') : `${names.slice(0, 3).join('、')} 等 ${names.length} 份`
})

watch(open, (v) => {
  if (!v) return
  Object.assign(form, { date: todayText(), remark: '' })
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ids = props.rows.map((r) => r.id)
  const act = props.mode === 'remove'
    ? () => removeContracts(ids, form.date, form.remark)
    : () => terminateContracts(ids, form.date, form.remark)
  if (await submitWithToast(act, `合同已${action.value}`)) {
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
    :title="title"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      将为 {{ payload }} 记录{{ action }}日期与原因；状态改为「已{{ action }}」。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          :label="`${action}日期`"
          required
        >
          <OaDateField
            v-model="form.date"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField :label="`${action}原因`">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
            placeholder="选填，会写进合同的结束原因"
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
          class="btn danger"
          :disabled="busy"
          @click="save"
        >
          <X class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : `确认${action}` }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
