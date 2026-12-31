<script setup lang="ts">
// 批量续签弹窗 — 照 coding-write-modal 钦定模板
// 接续口径: 勾选「接续原合同」= 新合同起期取旧合同结束日次日 (旧合同无结束日时回退签订日);
// 不勾 = 新合同从签订日起算。结束日必填, 逐条容错, 失败行明细经汇总错误上屏。
import { computed, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { renewContracts, type ContractRow } from '@/data/personnelContract'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 要续签的合同 (单行动作与批量动作共用; 空数组 = 弹窗不打开) */
  rows: ContractRow[]
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ endDate: '', signDate: todayText(), keepContinue: true })
const { isDirty } = useFormDirty(form, open)

const ids = computed(() => props.rows.map((r) => r.id))
const summary = computed(() => {
  const names = props.rows.map((r) => `${r.empName}（${r.contractNo}）`)
  return names.length <= 3 ? names.join('、') : `${names.slice(0, 3).join('、')} 等 ${names.length} 份`
})

watch(open, (v) => {
  if (!v) return
  Object.assign(form, { endDate: '', signDate: todayText(), keepContinue: true })
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => renewContracts(ids.value, form.endDate, form.signDate, form.keepContinue),
    '合同已续签',
  )) {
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
    title="续签合同"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      将为 {{ summary }} 生成新合同。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="续签结束日期"
          required
        >
          <OaDateField
            v-model="form.endDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="签订日期">
          <OaDateField
            v-model="form.signDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <label class="flex items-start gap-2 rounded-[10px] border border-line px-3 py-2.5">
          <input
            v-model="form.keepContinue"
            type="checkbox"
            class="mt-0.5 h-4 w-4 accent-accent"
          >
          <span class="text-[12.5px] leading-[1.7] text-ink-2">
            接续原合同：新合同从原合同结束日次日起算；原合同无结束日（长期）时回退为签订日
          </span>
        </label>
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
          :disabled="busy"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '续签中…' : '确认续签' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
