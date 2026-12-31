<script setup lang="ts">
// 结算申请催促弹窗 — 对照 docs/sync/diff-R13-settle.md §6 44 与 SRC pages/Settle.vue:333-370,637-649
// 「点一下就催」改成本页弹窗：说明 textarea 按有无牵连等待预填，可改。渠道恒为站内消息 (企业微信/邮件拍板不做)。
// 2026-11-07 起催办真发站内信给被催的项目负责人: 预览 = 服务端用与实发同一组装函数出的原文 (urgePreview),
// 不再前端现拼; 说明停顿后重取预览, 预览与输入框里那句对上才放行「确定」, 并把看过的预览带回去逐字对账。
import { computed, onBeforeUnmount, shallowRef, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { urgeNoteSeed, urgePreview } from '@/data/settles'
import type { UrgeMessage, UrgeRow } from '@/data/settles'

const props = defineProps<{ row: UrgeRow | null, month: string, error?: string }>()
const emit = defineEmits<{ close: []; save: [note: string, preview: UrgeMessage | null] }>()

/** 说明停止输入多久后重取预览 (ms) */
const PREVIEW_DEBOUNCE_MS = 400

const note = shallowRef('')
const preview = shallowRef<UrgeMessage | null>(null)
const previewErr = shallowRef('')
const pending = shallowRef(false)
let seq = 0
let timer: ReturnType<typeof setTimeout> | undefined
/** 最近一次排上的预览是按哪句说明取的 —— 输入框回到这句不重复取 (开弹窗重铺说明时也靠它不叠一次) */
let requested: string | null = null

async function loadPreview(r: UrgeRow, mySeq: number): Promise<void> {
  try {
    const got = await urgePreview(r, props.month, note.value)
    if (mySeq !== seq) return
    preview.value = got
    previewErr.value = ''
  } catch (e) {
    if (mySeq !== seq) return
    preview.value = null
    previewErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    if (mySeq === seq) pending.value = false
  }
}

/** 重取预览: 先置忙 (挡住「确定」), 停顿 delay 后只认最后一次请求的结果 */
function refresh(delay: number): void {
  clearTimeout(timer)
  const r = props.row
  const mySeq = ++seq
  requested = note.value.trim()
  if (!r) {
    pending.value = false
    return
  }
  pending.value = true
  timer = setTimeout(() => { void loadPreview(r, mySeq) }, delay)
}

// 每次开弹窗都重铺：说明回到该行的预填（SRC openUrge 同式）、旧预览清掉并立刻重取。
// 关掉要把 row 置 null，否则连着催同一个人时 watch 不触发、上一轮的编辑还留着。
watch(() => props.row, (r) => {
  if (!r) return
  note.value = urgeNoteSeed(r)
  preview.value = null
  previewErr.value = ''
  refresh(0)
}, { immediate: true })
watch(note, (v) => { if (v.trim() !== requested) refresh(PREVIEW_DEBOUNCE_MS) })
// 发送被拒 (如 STL-0031 内容刚变) 后立刻按最新数据重出预览, 让人看着新内容再确认
watch(() => props.error, (e) => { if (e) refresh(0) })
onBeforeUnmount(() => clearTimeout(timer))
const { isDirty } = useFormDirty(() => ({ note: note.value }), () => !!props.row)

/** 预览对得上当前说明才能发 (mock 轨无服务端预览, 不卡) */
const canSend = computed(() => !pending.value && !previewErr.value
  && (preview.value === null || preview.value.note === note.value.trim()))
</script>

<template>
  <Drawer
    :open="!!row"
    size="sm"
    :title="`催促 ${row?.pm ?? ''}`"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ month }} · 未完成 {{ row?.undone.length ?? 0 }} 张
    </template>

    <div class="space-y-3">
      <OaModalCard>
        <OaFormField label="催促说明">
          <OaTextarea v-model="note" />
        </OaFormField>
      </OaModalCard>

      <OaModalCard
        v-if="preview"
        tone="accent"
        data-test="urge-preview"
        :body-class="`px-3.5 py-3 text-[12.5px] leading-[1.7] text-ink-2 ${pending ? 'opacity-60' : ''}`"
      >
        <div class="text-[11.5px] text-ink-3">
          发给 {{ row?.pm }} 的站内消息
        </div>
        <div
          data-test="urge-preview-title"
          class="mt-1 font-semibold text-ink"
        >
          {{ preview.title }}
        </div>
        <div
          data-test="urge-preview-body"
          class="mt-1"
        >
          {{ preview.body }}
        </div>
      </OaModalCard>
    </div>

    <template
      v-if="previewErr || error"
      #footer-hint
    >
      <span class="font-semibold text-down">{{ previewErr || error }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="!canSend"
          @click="emit('save', note, preview)"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
