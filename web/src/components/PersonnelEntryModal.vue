<script setup lang="ts">
// 确认入职弹窗 (-1 未填写 → 1 试用 / 2 正式) — 照 coding-write-modal 钦定模板
// 未来入职日不在此预拦：放行给后端 PER-1006 出原句 (本仓有意偏离原站静默 no-op 的显式报错, 文案单源后端)。
import { reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { confirmEntry, PROBATION_OPTIONS, type PersonnelRow } from '@/data/personnel'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 目标员工行 (当前页列表行回传) */
  row: PersonnelRow | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ hireDate: '', probationMonths: 3 as number })
const { isDirty } = useFormDirty(form, open)

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出, 词面照原 option
const probationOpts = PROBATION_OPTIONS.map((n) => ({ v: String(n), t: n === 0 ? '0（无试用期，直接转正式）' : `${n} 个月` }))
function onProbationMonths(v: string): void { form.probationMonths = Number(v) }

watch(() => props.row, (row) => {
  if (row) {
    // 回填建档时填过的拟入职日期与试用期; 缺省当天 / 3 个月 (0 = 无试用期直接转正式)
    form.hireDate = row.hireDate || todayText()
    form.probationMonths = row.probationMonths ?? 3
  }
}, { immediate: true })

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  if (await submitWithToast(() => confirmEntry(row.id, form.hireDate, form.probationMonths), '已确认入职')) {
    emit('done')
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
    title="确认入职"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      员工「{{ row?.empName }}」当前状态「{{ row?.workStatusText }}」。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="入职日期"
          required
        >
          <OaDateField
            v-model="form.hireDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField
          label="试用期月数"
          required
        >
          <OaSelect
            :model-value="String(form.probationMonths)"
            class="w-full"
            size="md"
            :options="probationOpts"
            placeholder=""
            @update:model-value="onProbationMonths"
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
          :disabled="busy"
          @click="submit"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认入职' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
