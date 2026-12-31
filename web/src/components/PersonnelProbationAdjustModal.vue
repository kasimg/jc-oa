<script setup lang="ts">
// 调整转正日期弹窗 — 改试用期月数重算应转正日 (0~6), 仅试用期员工 (服务端闸状态)
// 形态照目标站 p19 转正管理行内「调整转正日期」; 提交走 POST /employee/probation-adjust。
import { computed, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { adjustProbation } from '@/data/personnel'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 目标员工行 (只读 id/姓名/入职日/当前试用月数) */
  row: { id: string; empName: string; hireDate: string; probationMonths: number | null } | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const months = ref(1)
const { isDirty } = useFormDirty(() => ({ months: months.value }), open)

const PROBATION_CHOICES = [0, 1, 2, 3, 4, 5, 6]
// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出, 词面照原 option
const probationOpts = PROBATION_CHOICES.map((m) => ({ v: String(m), t: m === 0 ? '无试用期' : `${m} 个月` }))
function onMonths(v: string): void { months.value = Number(v) }

watch(() => props.row, () => {
  months.value = props.row?.probationMonths ?? 1
}, { immediate: true })

/** 重算后应转正日预览 (入职日 + N 月; 缺入职日不预览, 口径单源后端 probationDue) */
const duePreview = computed(() => {
  const hire = props.row?.hireDate
  if (!hire) return ''
  const d = new Date(`${hire}T00:00:00`)
  d.setMonth(d.getMonth() + months.value)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
})

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  if (await submitWithToast(() => adjustProbation(row.id, months.value), '已调整转正日期')) {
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
    title="调整转正日期"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      员工「{{ row?.empName }}」当前试用期 {{ row?.probationMonths === null ? '未填' : `${row?.probationMonths} 个月` }}。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="试用期(月)"
          :hint="`入职日 ${row?.hireDate || '—'} + 试用期 → 应转正日 ${duePreview || '按当天'}（今天 ${todayText()}）`"
        >
          <OaSelect
            :model-value="String(months)"
            class="w-full"
            size="md"
            :options="probationOpts"
            placeholder=""
            @update:model-value="onMonths"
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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
