<script setup lang="ts">
// 主数据删除申请弹窗 (客户/项目/供应商三详情页共用; 抄 coding-write-modal 模板):
// Drawer 壳 + busy 守卫 + useResetOnOpen + submitWithToast 唯一写反馈; 查库/业务校验只在后端。
import { shallowRef } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  kindLabel: string
  targetId: string
  targetName: string
  /** 提交动作由调用方域注入 (公共组件不直连域 data 模块; A13) */
  submitFn: (id: string, reason: string) => Promise<void>
}>()
const emit = defineEmits<{ submitted: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const reason = shallowRef('')
const reasonErr = shallowRef('')
const { isDirty } = useFormDirty(() => reason.value, open)


// 二次打开抹回干净初值 (不保留上次草稿)
useResetOnOpen(open, () => {
  reason.value = ''
  reasonErr.value = ''
  busy.value = false
})

async function submit(): Promise<void> {
  if (busy.value) return
  const text = reason.value.trim()
  if (!text) {
    reasonErr.value = '删除原因为必填'
    return
  }
  reasonErr.value = ''
  busy.value = true
  if (await submitWithToast(() => props.submitFn(props.targetId, text), '删除申请已提交')) {
    emit('submitted')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="`申请删除${kindLabel}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      提交后生成审批单，由商务总监审核；审核期间该{{ kindLabel }}及子表全部锁定，通过后执行逻辑删除
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <div class="rounded-[8px] border border-line/70 bg-page/55 px-3 py-2 text-[12.5px] text-ink-2">
          删除对象：<span class="font-semibold text-ink">{{ targetName || targetId }}</span>
        </div>
        <OaFormField
          label="删除原因"
          required
          :error="reasonErr"
        >
          <OaTextarea
            v-model="reason"
            maxlength="500"
            class="w-full"
            placeholder="请填写删除原因（必填，将记录在删除留痕中）"
            @update:model-value="reasonErr = ''"
          />
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          :disabled="busy"
          @click="open = false"
        >
          再想想
        </button>
        <button
          class="btn danger"
          :disabled="busy"
          @click="submit"
        >
          {{ busy ? '提交中…' : '提交申请' }}
        </button>
      </div>
    </template>
    <template
      v-if="reasonErr"
      #footer-hint
    >
      <span
        class="font-medium text-down"
        role="alert"
      >{{ reasonErr }}</span>
    </template>
  </Drawer>
</template>