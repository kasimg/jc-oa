<script setup lang="ts">
// 通用「拍照识别填表」按钮 (2026-10-30 OCR 刀; 2026-12-22 加可选 biz, 默认 supplier):
// 选图 → 既有 /file/upload 落盘 (biz 决定关联域: 供应商材料默认 supplier, 收款管理发票 ar) →
// 识别口按单据类型分流 → emit('done', 结果)。一份图两用: 供应商调用方把回执挂进附件组;
// 收款管理发票只用于识别不回挂记录 (attached 无监听方即忽略)。组件只管 IO 链与忙碌态, 不弹成功提示
// (缺口文案是域知识, 调用方 onOcrDone 弹); 失败 toast err 不阻断 (照常手填) —— 与抽屉 pickSupFile 的
// 上传失败同款手写反馈 (A10 上传族存量形状)。
import { ref } from 'vue'
import { toast } from '@/stores/toast'
import { recognizeAttach, uploadAttach } from '@/data/attach'
import type { FileBiz, OcrDocType, OcrExtractResult, UploadMeta } from '@/biz/attach'

const props = withDefaults(defineProps<{ docType: OcrDocType, label: string, biz?: FileBiz }>(), { biz: 'supplier' })
const emit = defineEmits<{ attached: [file: UploadMeta], done: [result: OcrExtractResult] }>()

const busy = ref(false)

async function pick(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = '' // 允许连着选同一个文件
  if (!file || busy.value) return
  busy.value = true
  try {
    const meta = await uploadAttach(true, props.biz, file)
    emit('attached', meta)
    emit('done', await recognizeAttach(props.docType, meta.path))
  } catch (e) {
    toast(e instanceof Error ? e.message : '识别失败，请手填', 'err')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <label
    class="btn sm shrink-0 cursor-pointer"
    :class="busy ? 'pointer-events-none opacity-60' : ''"
  >
    {{ busy ? '识别中…' : label }}
    <input
      type="file"
      class="hidden"
      accept=".jpg,.jpeg,.png"
      @change="pick($event)"
    >
  </label>
</template>
