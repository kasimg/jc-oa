<script setup lang="ts">
// 调整合同类型弹窗 — 照 coding-write-modal 钦定模板
// 只换类型与编号, 起止日期不动; 新类型须启用且适配员工用工性质 (CTR-1006),
// 无固定期限/必填结束日等窗口口径可能拒 (CTR-1010/1011), 一律由后端原句上屏。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CONTRACT_TYPES, changeContractType, ensureContractBoot, type ContractRow } from '@/data/personnelContract'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 要调整类型的合同; null = 弹窗不打开 */
  row: ContractRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const typeId = ref('')
const { isDirty } = useFormDirty(() => ({ typeId: typeId.value }), open)

const options = computed(() => CONTRACT_TYPES.filter((t) => t.id !== props.row?.contractTypeId))

/** 下拉换装 OaSelect (2026-11-05 全仓统一刀): 头部空值槽词面照原 option「请选择类型」 */
const typeSelectOptions = computed(() => [
  { v: '', t: '请选择类型' },
  ...options.value.map((t) => ({ v: t.id, t: t.title })),
])

watch(open, (v) => {
  if (!v) return
  typeId.value = ''
  void ensureContractBoot()
}, { immediate: true })

async function save(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  if (await submitWithToast(() => changeContractType(row.id, typeId.value), '合同类型已调整')) {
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
    title="调整合同类型"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      合同 {{ row?.contractNo }}（{{ row?.empName }}）当前类型「{{ row?.contractTypeTitle || '—' }}」。
    </template>
    <OaModalCard>
      <OaFormField
        label="新合同类型"
        required
      >
        <OaSelect
          v-model="typeId"
          class="w-full"
          size="md"
          :options="typeSelectOptions"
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
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认调整' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
