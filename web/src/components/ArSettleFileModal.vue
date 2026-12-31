<script setup lang="ts">
// 上传客户结算单 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): AR 侧客户结算单附件, 真实文件先落盘再入库
import { ref, watch } from 'vue'
import { Paperclip, Upload, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { arUploadSettle, AR_ON, type Receivable } from '@/data/receivables'
import { uploadAttach } from '@/data/attach'
import { downloadLink, previewLink } from '@/biz/preview'
import { MAX_FILE_MB } from '@/utils/file'
import { sizeText as fileSize } from '@/utils/format'
import { useDialogForm } from '@/composables/useDialogForm'
import { toast } from '@/stores/toast'

const props = defineProps<{ row: Receivable }>()
const emit = defineEmits<{ close: [], done: [] }>()

const files = ref<{ id: string, name: string, size: number, path?: string }[]>([])
const input = ref<HTMLInputElement | null>(null)
/** 多文件顺序传进度 (FX8): 空串=闲, '2/5'=正在传第 2 个 —— 30MB 走得慢, 给「第几个」比转圈有用 */
const upProg = ref('')
const { isDirty } = useFormDirty(() => ({ files: files.value }), () => true)
const {
  err, saving, run: doUpload, reset, fail,
} = useDialogForm({
  // 必填前置: 行内红字保留 + toast err (useDialogForm 骨架不动, T2 出口在其入参里落)
  validate: () => {
    if (files.value.length) return ''
    toast('请至少添加一份附件', 'err')
    return '请至少添加一份附件'
  },
  act: async () => {
    const id = props.row.id // await 前先抓单号, 防止响应行重注后引用换指
    try {
      await arUploadSettle(id, files.value)
    } catch (e) {
      // 写失败 toast err; 再抛给 useDialogForm 落行内红字
      toast(e instanceof Error ? e.message : String(e), 'err')
      throw e
    }
  },
  after: () => {
    toast('结算单已上传')
    emit('close')
    emit('done')
  },
})
function addAttach(): void {
  input.value?.click()
}
async function onFiles(e: Event): Promise<void> {
  const inp = e.target as HTMLInputElement
  const picked = [...(inp.files ?? [])]
  inp.value = ''
  reset()
  // 真实文件先落盘拿相对路径, 再随 upload-settle 的附件项入库 (E5; mock 轨不发请求, path 为空)
  for (const [i, f] of picked.entries()) {
    upProg.value = `${i + 1}/${picked.length}`
    try {
      const meta = await uploadAttach(AR_ON, 'ar', f)
      files.value.push({ id: `au${Math.random().toString(36).slice(2, 10)}`, name: meta.name, size: meta.size, path: meta.path })
    } catch (e2) {
      fail(`文件上传失败：${e2 instanceof Error ? e2.message : String(e2)}`)
      toast(err.value, 'err')
    }
  }
  upProg.value = ''
}
watch(() => props.row, () => {
  files.value = []
  reset()
})
</script>

<template>
  <Drawer
    :open="true"
    size="sm"
    title="上传客户结算单"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      <span class="font-mono">{{ row.id }} · 应收核对附件</span>
    </template>
    <OaModalCard>
      <div class="space-y-3">
        <div class="text-[11.5px] text-ink-3">
          单个不超过 {{ MAX_FILE_MB }}MB · 支持 pdf / 图片 / office 文档 · 照片会自动压到长边 1600px 再传
        </div>
        <div>
          <button
            class="btn sm"
            :disabled="!!upProg"
            @click="addAttach"
          >
            <Paperclip class="h-[13px] w-[13px]" /> {{ upProg ? `上传中 ${upProg}…` : '添加附件' }}
          </button>
          <input
            ref="input"
            type="file"
            multiple
            class="hidden"
            @change="onFiles"
          >
          <div
            v-for="f in files"
            :key="f.id"
            class="mt-2 flex items-center gap-2 rounded-[8px] border border-line px-3 py-2 text-[12.5px]"
          >
            <span class="min-w-0 flex-1 truncate text-ink">{{ f.name }} <span class="text-ink-3">· {{ fileSize(f.size) }}</span></span>
            <!-- 待提交列表双钮 (2026-12-22): 可预览「预览」排前 +「下载」, 空 path (mock 轨) 不出钮；移除钮照旧 -->
            <a
              v-if="previewLink(f)"
              :href="previewLink(f)"
              target="_blank"
              rel="noopener"
              class="btn sm"
            >预览</a>
            <a
              v-if="downloadLink(f)"
              :href="downloadLink(f)"
              target="_blank"
              rel="noopener"
              class="btn sm"
            >下载</a>
            <button
              class="icon-btn"
              @click="files = files.filter((x) => x.id !== f.id)"
            >
              <X class="h-[14px] w-[14px]" />
            </button>
          </div>
        </div>
      </div>
    </OaModalCard>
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
          :disabled="!files.length || saving"
          @click="doUpload"
        >
          <Upload class="h-3.5 w-3.5" /> 上传并留痕
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
