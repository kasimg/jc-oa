<script setup lang="ts">
// 候选人漏斗状态流转弹窗 — 照 coding-write-modal 钦定模板
// 目标档只列「行当前状态」的单链许可档 (allowedTargets 与后端 RecruitmentStageEnum 同表, 少出死钮);
// 行状态可能已过期 (别人先流转了), 提交的越级/终局再流转由后端 REC-1021/1022 显式拒, 原句上屏。
// 备注按 DTO 可空 (淘汰/放弃动因留痕位), 每次成功流转落一行 append-only 留痕。
import { computed, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  allowedTargets, stageLabel, transitionRecruitmentCandidate, type RecruitmentCandidateRow,
} from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 要流转的候选行 (列表「流转状态」传入); null = 未选中 */
  candidate?: RecruitmentCandidateRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive<{ targetStatus: number; remark: string }>({ targetStatus: 0, remark: '' })
const { isDirty } = useFormDirty(form, open)

/** 目标档候选 = 行当前状态的许可出边 (打开时定一次; 终局档无出边, 父层本就不出钮) */
const targetOptions = computed(() =>
  allowedTargets(props.candidate?.status ?? -1).map((code) => ({ code, label: stageLabel(code) })))

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出, 词面照原 option
const targetSelectOpts = computed(() => targetOptions.value.map((t) => ({ v: String(t.code), t: t.label })))
function onTargetStatus(v: string): void { form.targetStatus = Number(v) }

watch(() => [open.value, props.candidate?.id] as const, ([isOpen]) => {
  if (isOpen) Object.assign(form, { targetStatus: targetOptions.value[0]?.code ?? 0, remark: '' })
}, { immediate: true })

async function save(): Promise<void> {
  const row = props.candidate
  if (!row || busy.value) return
  busy.value = true
  const label = stageLabel(form.targetStatus)
  const okMsg = `已流转为「${label}」`
  if (await submitWithToast(
    () => transitionRecruitmentCandidate({ id: row.id, targetStatus: form.targetStatus, remark: form.remark }),
    okMsg,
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
    :title="`流转状态 · ${candidate?.name ?? ''}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      当前档位「{{ candidate?.statusText || stageLabel(candidate?.status ?? -1) }}」。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="流转目标档"
          required
        >
          <OaSelect
            :model-value="String(form.targetStatus)"
            class="iw-m"
            size="md"
            :options="targetSelectOpts"
            placeholder=""
            @update:model-value="onTargetStatus"
          />
        </OaFormField>
        <OaFormField label="流转备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
            placeholder="动因留痕，如 面试未通过原因（可空）"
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
          :disabled="busy || !targetOptions.length"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '流转中…' : '确认流转' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
