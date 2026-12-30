<script setup lang="ts">
// 附件选择唯一件 (样式统一 刀5): hidden input + uploadAttach 上传流收编, 观感以原审批附件选择器为基准;
// v-model = AttachFile[] 七键 (biz/attach 单源), 消费方只给轨开关/域/上限/标签, 不新造第二套上传流。
import { computed, shallowRef } from 'vue'
import { Paperclip, X } from 'lucide-vue-next'
import { downloadLink, previewLink } from '@/biz/preview'
import type { AttachFile, FileBiz } from '@/biz/attach'
import { uploadAttach } from '@/data/attach'
import { MAX_FILE_MB } from '@/utils/file'
import { nowStr } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = withDefaults(defineProps<{
  /** 消费域的接口轨开关 (与写链同档; mock 轨不发请求、path 空串) */
  apiOn: boolean
  /** 附件域 (后端 FileStore biz 同字) */
  biz: FileBiz
  /** 附件个数上限 (业务参数由调用方算好传现值) */
  limit: number
  /** 标签词面; 缺省 = 附件（可空，至多 N 个，单个不超过 XMB） */
  label?: string
  /** 只读查看: 隐藏上传/移除, 保留已有凭证的预览/下载 */
  readOnly?: boolean
}>(), { label: undefined, readOnly: false })

const model = defineModel<AttachFile[]>({ default: () => [] })
const uploading = shallowRef(false)
const labelText = computed(() => props.label
  ?? `附件（可空，至多 ${props.limit} 个，单个不超过 ${MAX_FILE_MB}MB）`)
// 双实例不串 (id 随机段; 隐藏 input 的取用键)
const inputId = `attach-picker-${Math.random().toString(36).slice(2, 8)}`

function pick(): void {
  document.getElementById(inputId)?.click()
}

function removeAttach(id: string): void {
  model.value = model.value.filter((a) => a.id !== id)
}

async function onFiles(ev: Event): Promise<void> {
  const files = (ev.target as HTMLInputElement).files
  if (!files?.length) return
  const room = props.limit - model.value.length
  uploading.value = true
  for (const f of Array.from(files).slice(0, Math.max(room, 0))) {
    try {
      const meta = await uploadAttach(props.apiOn, props.biz, f)
      model.value = [...model.value, {
        id: `at${Math.random().toString(36).slice(2, 10)}`,
        ...meta,
        at: nowStr(),
        by: '',
        path: meta.path,
      }]
    } catch (e) {
      toast(e instanceof Error ? e.message : '文件上传失败', 'err')
    }
  }
  uploading.value = false
  ;(ev.target as HTMLInputElement).value = ''
}
</script>

<template>
  <div class="attach-picker">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ labelText }}</label>
    <button
      v-if="!readOnly"
      class="btn sm"
      type="button"
      :disabled="uploading || model.length >= limit"
      @click="pick"
    >
      <Paperclip class="mr-1 h-3.5 w-3.5" />{{ uploading ? '上传中…' : '添加附件' }}
    </button>
    <input
      v-if="!readOnly"
      :id="inputId"
      class="hidden"
      type="file"
      multiple
      @change="onFiles"
    >
    <div
      v-if="readOnly && !model.length"
      class="mt-1.5 text-[12px] text-ink-3"
    >
      无凭证附件
    </div>
    <ul
      v-if="model.length"
      class="mt-2 space-y-1.5"
    >
      <li
        v-for="a in model"
        :key="a.id"
        class="flex items-center justify-between gap-2 rounded-[8px] border border-line bg-panel px-3 py-1.5 text-[12.5px]"
      >
        <span class="min-w-0 truncate text-ink"><Paperclip class="mr-1 inline h-3 w-3 text-ink-3" />{{ a.name }}</span>
        <span class="flex shrink-0 items-center gap-1">
          <!-- 双钮 (2026-12-22): 可预览「预览」+「下载」, 不可预览仅「下载」, 无实体件均不渲染 -->
          <a
            v-if="previewLink(a)"
            :href="previewLink(a)"
            target="_blank"
            rel="noopener"
            class="btn sm"
          >预览</a>
          <a
            v-if="downloadLink(a)"
            :href="downloadLink(a)"
            target="_blank"
            rel="noopener"
            class="btn sm"
          >下载</a>
          <button
            v-if="!readOnly"
            v-oa-tip="'移除附件'"
            class="icon-btn shrink-0"
            @click="removeAttach(a.id)"
          >
            <X class="h-3.5 w-3.5" />
          </button>
        </span>
      </li>
    </ul>
  </div>
</template>