<script setup lang="ts">
// 面试结果登记弹窗 — 照 coding-write-modal 钦定模板 (待面态行专用)
// 三选一: 完成/爽约 走 finish (opinion = 结果意见, 必填在前端拦; 后端 opinion 可空, 以后端闸为准);
// 取消 走 cancel (reason 折写备注位留痕, 可空)。完成/爽约/取消皆定格 (REC-1065),
// 列表行过期时提交被拒 —— 后端原句经 submitWithToast 上屏。
import { reactive, ref, watch } from 'vue'
import { ArrowLeft, Check } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  INTERVIEW_STATUSES, cancelRecruitmentInterview, finishRecruitmentInterview,
  type RecruitmentInterviewRow,
} from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标面试行 (只应是待面态; 定格态提交由后端拒) */
  interview?: RecruitmentInterviewRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

/** 结果选项码 (2/3 走 finish, 4 走 cancel; 文案在此为动作选项不是状态标签映射, 与后端 statusText 同词) */
const RESULT_OPTIONS: readonly { code: number; label: string }[] = [
  { code: INTERVIEW_STATUSES.done, label: '完成' },
  { code: INTERVIEW_STATUSES.absent, label: '爽约' },
  { code: INTERVIEW_STATUSES.cancelled, label: '取消' },
]

const form = reactive<{ result: number; opinion: string }>({ result: INTERVIEW_STATUSES.done, opinion: '' })
const { isDirty } = useFormDirty(form, open)

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出, 词面照原 option
const resultOpts = RESULT_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onResult(v: string): void { form.result = Number(v) }

watch(() => [open.value, props.interview?.id] as const, ([isOpen]) => {
  if (isOpen) Object.assign(form, { result: INTERVIEW_STATUSES.done, opinion: '' })
}, { immediate: true })

const isCancel = (): boolean => form.result === INTERVIEW_STATUSES.cancelled

async function save(): Promise<void> {
  const row = props.interview
  if (!row || busy.value) return
  busy.value = true
  const opinion = form.opinion.trim()
  if (isCancel()) {
    const passed = await submitWithToast(() => cancelRecruitmentInterview({ id: row.id, reason: opinion }), '面试已取消')
    if (passed) { emit('saved'); open.value = false }
  } else {
    // 完成必填意见的薄预检在 data 层 finishRecruitmentInterview (「登记完成请填写结果意见」);
    // 后端 opinion 可空, 越界形态最终以后端闸为准
    const label = RESULT_OPTIONS.find((o) => o.code === form.result)?.label ?? ''
    const passed = await submitWithToast(
      () => finishRecruitmentInterview({ id: row.id, result: form.result, opinion }),
      `面试已登记为「${label}」`,
    )
    if (passed) { emit('saved'); open.value = false }
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`登记面试结果 · ${interview?.candidateName ?? ''}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      候选人 {{ interview?.candidateName }} · {{ interview?.interviewAt }}（{{ interview?.wayText }}）。完成后该面试即定格。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="结果"
          required
        >
          <OaSelect
            :model-value="String(form.result)"
            class="iw-m"
            size="md"
            :options="resultOpts"
            placeholder=""
            @update:model-value="onResult"
          />
        </OaFormField>
        <OaFormField
          :label="isCancel() ? '取消原因' : '结果意见'"
          :required="form.result === INTERVIEW_STATUSES.done"
        >
          <OaTextarea
            v-model="form.opinion"
            maxlength="500"
            :placeholder="isCancel() ? '为什么取消（可空，留痕在备注位）' : '面试表现与结论（登记「完成」必填）'"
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
          <ArrowLeft class="h-3.5 w-3.5" /> 返回
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认登记' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
