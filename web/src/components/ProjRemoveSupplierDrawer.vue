<script setup lang="ts">
// 移除项目供应商 (ADR-0014): 只删该供应商在本项目的计价条目 (含区间), 档案与业务记录保留;
// 有业务数据不硬拦, 确认框列明影响 + 原因必填。照 ProjRecycleDrawer 模板 (Drawer + submitWithToast + busy 守卫)。
import { computed, shallowRef, watch } from 'vue'
import { Trash2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { removeParty } from '@/data/projectPartyRemove'
import type { Project } from '@/data/projects'
import { refreshSettles, SETTLE_APPLIES, supName as supNameOf } from '@/data/settles'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ project?: Project | null, supId: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const reason = shallowRef('')
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(() => ({ reason: reason.value }), () => open.value && !!props.project)

useResetOnOpen(open, () => {
  reason.value = ''
  err.value = ''
})
watch(open, (isOpen) => {
  if (isOpen) void refreshSettles().catch(() => {})
})

const supName = computed(() => supNameOf(props.supId))
const party = computed(() => props.project?.parties.find((q) => q.sup === props.supId) ?? null)
const itemCount = computed(() => party.value?.items.length ?? 0)
const rangeCount = computed(() => (party.value?.items ?? []).reduce((s, i) => s + (i.ranges?.length ?? 0), 0))
const doneTotal = computed(() => (party.value?.items ?? []).reduce((s, i) => s + (Number(i.done) || 0), 0))
const dailyCount = computed(() => (props.project?.daily ?? []).filter((d) => d.sup === props.supId).length)
const applies = computed(() => props.project
  ? SETTLE_APPLIES.filter((a) => a.proj === props.project!.id && a.sup === props.supId)
  : [])
const pendingApplies = computed(() => applies.value.filter((a) => a.state !== APPLY_STATES.done).length)

async function confirm(): Promise<void> {
  const project = props.project
  if (!project || busy.value) return
  const why = reason.value.trim()
  err.value = why ? '' : '移除供应商原因为必填'
  if (!why) return
  busy.value = true
  if (await submitWithToast(() => removeParty(project.id, props.supId, supName.value, why), '已移除供应商')) {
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
    :title="`移除供应商：${supName}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <div class="space-y-2 text-[13px] leading-[1.7] text-ink-2">
          <p>
            将从项目移除「{{ supName }}」，并删除其在本项目的 <b>{{ itemCount }}</b> 条计价明细<span v-if="rangeCount">（含 {{ rangeCount }} 个价格区间）</span>。删除后不可恢复。
          </p>
          <p>供应商档案与已有业务记录（结算申请、进项发票、历史日报、完成量、基地任务等）保留不动。</p>
          <div
            v-if="applies.length || doneTotal || dailyCount"
            class="flex items-start gap-2.5 rounded-[8px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-ink-2"
          >
            <span>
              提示：该供应商在本项目<span v-if="applies.length">已有 {{ applies.length }} 条结算申请<span v-if="pendingApplies">（其中 {{ pendingApplies }} 条未完结）</span></span><span v-if="applies.length && (doneTotal || dailyCount)">、</span><span v-if="doneTotal">完成量 {{ doneTotal }}</span><span v-if="doneTotal && dailyCount">、</span><span v-if="dailyCount">按供应商归集的历史日报 {{ dailyCount }} 天</span>；移除后业务记录保留，关联的计价明细将随挂载移除。
            </span>
          </div>
        </div>
        <OaFormField
          label="移除原因"
          required
          :error="err"
        >
          <OaTextarea
            v-model="reason"
            placeholder="例如：供应商选错了，误挂入本项目"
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
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          class="btn danger"
          :disabled="busy"
          @click="confirm"
        >
          <Trash2 class="h-[14px] w-[14px]" /> 确认移除
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="font-medium text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
