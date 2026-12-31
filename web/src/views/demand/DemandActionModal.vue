<script setup lang="ts">
// 需求动作弹窗 — 理由类四动作 (撤回/驳回/退回/强制完成) + 完成 (处理说明+工作量) + 改派受理人。
// 受理 (0→1) 与验收评分各有独立入口, 不进本窗。写反馈只走 submitWithToast (A10); 必填红字先行。
import { computed, reactive, shallowRef } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  DEMAND_WORKLOAD_OPTIONS, type DemandActionModalKind,
} from '@/biz/demand'
import {
  cancelDemand, finishDemand, forceFinishDemand, reassignDemand, rejectDemand, returnDemand,
  DEMAND_TEXT_MAX, type DemandRow,
} from '@/data/demand'
import { PERSON_ACCOUNTS, loadPersonCandidates } from '@/data/personSource'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  kind: DemandActionModalKind
  row: DemandRow | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })

const form = reactive({ reason: '', handleNote: '', workload: '', handlerId: '' })
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(form, open)

const META: Record<DemandActionModalKind, {
  title: string
  ok: string
  okMsg: string
  placeholder: string
  danger: boolean
}> = {
  cancel: { title: '撤回需求', ok: '确认撤回', okMsg: '需求已撤回', placeholder: '撤回理由（必填）', danger: true },
  reject: { title: '驳回需求', ok: '确认驳回', okMsg: '需求已驳回', placeholder: '驳回理由（必填）', danger: true },
  return: { title: '退回需求', ok: '确认退回', okMsg: '需求已退回', placeholder: '退回理由（必填）', danger: false },
  forceFinish: { title: '强制完成', ok: '确认强制完成', okMsg: '需求已强制完成', placeholder: '强制完成理由（必填）', danger: true },
  finish: { title: '完成需求', ok: '提交验收', okMsg: '需求已完成并提交验收', placeholder: '处理说明（必填）', danger: false },
  reassign: { title: '改派受理人', ok: '保存', okMsg: '受理人已改派', placeholder: '', danger: false },
}

const meta = computed(() => META[props.kind])
const workloadOpts = DEMAND_WORKLOAD_OPTIONS.map((w) => ({ v: String(w.code), t: w.label }))
const personOptions = computed(() => PERSON_ACCOUNTS.map((r) => ({ v: r.userId, t: r.nickname })))
/** 理由类 = 只有 reason 一格 (finish 走处理说明, reassign 走选人) */
const reasonKind = computed(() => props.kind === 'cancel' || props.kind === 'reject'
  || props.kind === 'return' || props.kind === 'forceFinish')

useResetOnOpen(open, () => {
  Object.assign(form, { reason: '', handleNote: '', workload: '', handlerId: '' })
  err.value = ''
  if (props.kind === 'reassign') void loadPersonCandidates().catch(() => {})
})

function validate(): string {
  if (!props.row?.id) return '缺少需求 id'
  if (reasonKind.value && !form.reason.trim()) return '理由不能为空'
  if (props.kind === 'finish') {
    if (!form.handleNote.trim()) return '处理说明不能为空'
    if (!form.workload) return '请选择工作量档位'
  }
  if (props.kind === 'reassign' && !form.handlerId) return '请选择新受理人'
  return ''
}

async function save(): Promise<void> {
  if (busy.value) return
  const msg = validate()
  if (msg) {
    err.value = msg
    return
  }
  err.value = ''
  busy.value = true
  const id = props.row?.id ?? ''
  const kind = props.kind
  const ok = kind === 'cancel'
    ? await submitWithToast(() => cancelDemand(id, form.reason), meta.value.okMsg)
    : kind === 'reject'
      ? await submitWithToast(() => rejectDemand(id, form.reason), meta.value.okMsg)
      : kind === 'return'
        ? await submitWithToast(() => returnDemand(id, form.reason), meta.value.okMsg)
        : kind === 'forceFinish'
          ? await submitWithToast(() => forceFinishDemand(id, form.reason), meta.value.okMsg)
          : kind === 'finish'
            ? await submitWithToast(() => finishDemand(id, form.handleNote, Number(form.workload)), meta.value.okMsg)
            : await submitWithToast(() => reassignDemand(id, form.handlerId), meta.value.okMsg)
  busy.value = false
  if (ok) {
    emit('done')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="personal"
    :title="meta.title"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      {{ row ? `${row.code} · ${row.title}` : '—' }}
    </template>
    <OaModalCard body-class="space-y-3.5">
      <OaFormField
        v-if="reasonKind"
        label="理由"
        required
        span="full"
        :error="err === '理由不能为空' ? err : ''"
      >
        <OaTextarea
          v-model="form.reason"
          :maxlength="DEMAND_TEXT_MAX"
          :placeholder="meta.placeholder"
        />
      </OaFormField>
      <template v-else-if="kind === 'finish'">
        <OaFormField
          label="处理说明"
          required
          span="full"
          :error="err === '处理说明不能为空' ? err : ''"
        >
          <OaTextarea
            v-model="form.handleNote"
            :maxlength="DEMAND_TEXT_MAX"
            placeholder="做了什么、结果如何（必填）"
          />
        </OaFormField>
        <OaFormField
          label="工作量档位"
          required
          span="full"
          :error="err === '请选择工作量档位' ? err : ''"
        >
          <OaChoiceField
            v-model="form.workload"
            :options="workloadOpts"
            layout="row"
          />
        </OaFormField>
      </template>
      <OaFormField
        v-else
        label="新受理人"
        required
        span="full"
        :error="err === '请选择新受理人' ? err : ''"
      >
        <OaSelect
          v-model="form.handlerId"
          class="w-full"
          size="md"
          :options="personOptions"
          placeholder="请选择新受理人"
        />
      </OaFormField>
    </OaModalCard>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-[12px] font-semibold text-down">{{ err }}</span>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn"
          :class="meta.danger ? 'danger' : 'primary'"
          :disabled="busy"
          @click="save"
        >
          <Check class="mr-1 h-3.5 w-3.5" />{{ busy ? '处理中…' : meta.ok }}
        </button>
      </div>
    </template>
  </Drawer>
</template>