<script setup lang="ts">
// 项目状态逆流转抽屉 (已收款 → 执行中): 照 coding-write-modal 模板 (Drawer 壳 + submitWithToast 收口 + busy 守卫)。
// 原因必填 (PRJ-0069 同句); 同月重复仅追加提示不拦; 成功后 emit saved 由父层重算派生行。
import { RotateCcw, X } from 'lucide-vue-next'
import { shallowRef } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { recycleProject } from '@/data/projectRecycle'
import type { Project } from '@/data/projects'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ project?: Project | null; times: number }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const reason = shallowRef('')
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(() => ({ reason: reason.value }), open)

useResetOnOpen(open, () => {
  reason.value = ''
  err.value = ''
})

async function confirm(): Promise<void> {
  const project = props.project
  if (!project || busy.value) return
  const why = reason.value.trim()
  err.value = why ? '' : '回到执行中必须填原因'
  if (!why) return
  busy.value = true
  if (await submitWithToast(() => recycleProject(project.id, why), '项目已回到执行中')) {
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
    title="回到执行中：已收款 → 执行中"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-2 text-[13px] leading-[1.7] text-ink-2">
        <p>回到执行中后开启新一轮执行，历史记录保留。</p>
        <p v-if="times > 0">
          本项目本月已回到执行中 {{ times }} 次，确认继续？
        </p>
      </div>
      <OaFormField
        class="mt-4"
        label="回到原因"
        required
        :error="err"
      >
        <OaTextarea
          v-model="reason"
          placeholder="例如：本月结算完成，下月继续执行"
        />
      </OaFormField>
    </OaModalCard>
    <template #footer-hint>
      <span
        v-if="err"
        class="text-[12.5px] font-semibold text-down"
      >{{ err }}</span>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="confirm"
        >
          <RotateCcw class="h-[14px] w-[14px]" /> 确认回到执行中
        </button>
      </div>
    </template>
  </Drawer>
</template>