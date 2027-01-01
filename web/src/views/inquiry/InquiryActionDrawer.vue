<script setup lang="ts">
// 询报价记录状态动作抽屉: 标记未成交 (可选原因) / 关联项目 (按项目编号, 成交立项后).
// Drawer + useFormDirty + useResetOnOpen + submitWithToast 配方; 状态闸仍归服务端.
import { computed, reactive, shallowRef } from 'vue'
import { Link2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { INQUIRY_LOST_REASON_MAX } from '@/biz/inquiry'
import {
  linkInquiryProject, markInquiryLost, type InquiryRow,
} from '@/data/inquiries'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  mode: 'lost' | 'link'
  row: InquiryRow | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })

const form = reactive({ reason: '', projectCode: '' })
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(form, open)

const isLost = computed(() => props.mode === 'lost')
const title = computed(() => (isLost.value ? '标记未成交' : '关联项目'))
const okText = computed(() => (isLost.value ? '确认未成交' : '确认关联'))

useResetOnOpen(open, () => {
  form.reason = ''
  form.projectCode = ''
  err.value = ''
})

function validate(): string {
  if (!props.row) return '询报价记录不存在'
  if (!isLost.value && !form.projectCode.trim()) return '请填写项目编号'
  return ''
}

async function submit(): Promise<void> {
  if (busy.value || !props.row) return
  const msg = validate()
  if (msg) {
    err.value = msg
    return
  }
  err.value = ''
  busy.value = true
  const row = props.row
  const ok = isLost.value
    ? await submitWithToast(() => markInquiryLost(row.id, form.reason.trim()), '已标记未成交')
    : await submitWithToast(() => linkInquiryProject(row.id, form.projectCode.trim()), '已关联项目')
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
    :title="title"
    :dirty="isDirty"
    :busy="busy"
    size="sm"
    @close="open = false"
  >
    <template #subtitle>
      <template v-if="isLost">
        {{ row?.code || '—' }} · 记录保留可查，不影响任何项目应收或供应商应付
      </template>
      <template v-else>
        {{ row?.code || '—' }} · 成交立项后按项目编号关联，项目详情可回溯最初询价与报价条件
      </template>
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <div
          v-if="isLost"
          class="rounded-[9px] border border-line bg-panel-2 px-3 py-2.5 text-[12.5px] text-ink-2"
        >
          客户：<b class="text-ink">{{ row?.customerName || '—' }}</b>
          · 报价：<b class="text-ink">{{ row?.quotePrice || '—' }}</b>
          / <b class="text-ink">{{ row?.quoteAmount || '—' }}</b>
        </div>
        <OaFormField
          v-if="isLost"
          label="未成交原因（可选）"
          :error="err"
        >
          <OaTextarea
            v-model="form.reason"
            :maxlength="INQUIRY_LOST_REASON_MAX"
            placeholder="如 客户预算不足 / 报价过高 / 项目暂缓"
          />
        </OaFormField>
        <OaFormField
          v-else
          label="项目编号"
          required
          :error="err"
          hint="仅跟进中记录可关联一次；关联后记录转为已成交并与项目双向追溯"
        >
          <input
            v-model="form.projectCode"
            class="inp h-9 w-full text-[13px]"
            maxlength="128"
            placeholder="输入目标项目编号，如 project-20261225-1"
          >
        </OaFormField>
      </div>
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
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="submit"
        >
          <Link2
            v-if="!isLost"
            class="mr-1 h-3.5 w-3.5"
          />
          {{ busy ? '提交中…' : okText }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
