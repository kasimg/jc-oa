<script setup lang="ts">
// 附件盒 (SRC components/AttachBox.vue 的只读形态) —— 本仓当前唯一消费点是客户合同明细抽屉
// 的「电子合同」区, 上传支路待合同/供应商写链需要时再补, 不做假装的上传按钮。
// 两条与 SRC 一致的口径: 附件凭鉴权接口取不走静态目录; 尺寸按字节三分段显示 (SRC fmtSize)。
// 钦定样板 (仓根模板映射表引用): 文件清单/下载行唯一展示样板照此。
// 分组形态 (页面模板统一 刀0): 传 groups 时每组一个分组头 + 组内文件行 (行结构同单列表), 空组显「无附件」;
// 不传 groups 走 modelValue 单列表, 渲染与分组能力上线前逐字一致 (含总空态「无附件」)。
import { computed } from 'vue'
import { downloadLink, previewLink } from '@/biz/preview'

export interface AttachFile {
  name: string
  size: number // 字节
  url?: string // 附件地址; mock 轨为空串则不渲染链接 (合同 files 只存 url, 反解 path 走 biz/preview)
  path?: string // 实体路径 (直给 path 的消费方)
}

const props = withDefaults(defineProps<{
  modelValue?: AttachFile[]
  readonly?: boolean
  /** 分组形态 (如「营业执照」「资质证书」各一组); 传了就不看 modelValue, 每组头 + 文件行, 空组显「无附件」 */
  groups?: { title: string, files: AttachFile[] }[]
}>(), {
  modelValue: () => [],
  readonly: false,
  groups: undefined,
})

/** 渲染段: 传 groups 按组逐段 (空数组 = 无组无渲染); 不传折成单段走 modelValue (title 空 = 不出组头) —— 行结构只写一遍 */
const sections = computed<{ title: string, files: AttachFile[] }[]>(() =>
  props.groups ?? [{ title: '', files: props.modelValue }])

/** SRC AttachBox fmtSize 同款: <1KB 显 B, <1MB 显 KB, 否则 MB 一位小数 */
function fmtSize(n: number): string {
  if (n < 1024) return `${n} B`
  if (n < 1048576) return `${(n / 1024).toFixed(0)} KB`
  return `${(n / 1048576).toFixed(1)} MB`
}
</script>

<template>
  <div>
    <template
      v-for="(sec, si) in sections"
      :key="sec.title + si"
    >
      <div
        v-if="sec.title"
        class="mb-2 text-[12px] font-semibold text-ink-2"
        :class="si > 0 ? 'mt-3' : ''"
      >
        {{ sec.title }}
      </div>
      <div
        v-if="!sec.files.length"
        class="text-[12px] text-ink-3"
      >
        无附件
      </div>
      <div
        v-for="(f, i) in sec.files"
        :key="f.name + i"
        class="flex items-center gap-3 rounded-lg bg-panel-2 px-5 py-3"
      >
        <a
          v-if="f.url"
          :href="f.url"
          target="_blank"
          rel="noopener"
          class="text-[12.5px] text-accent hover:underline"
        >{{ f.name }}</a>
        <span
          v-else
          class="text-[12.5px] text-ink"
        >{{ f.name }}</span>
        <span class="text-[11px] text-ink-3">{{ fmtSize(f.size || 0) }}</span>
        <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」(预览排前), 不可预览仅「下载」; 无实体件显演示档 -->
        <span
          v-if="downloadLink(f)"
          class="ml-auto flex shrink-0 items-center gap-1"
        >
          <a
            v-if="previewLink(f)"
            class="btn sm"
            :href="previewLink(f)"
            target="_blank"
            rel="noopener"
          >预览</a>
          <a
            class="btn sm"
            :href="downloadLink(f)"
            target="_blank"
            rel="noopener"
          >下载</a>
        </span>
        <span
          v-else
          class="ml-auto text-[11px] text-ink-3"
        >演示档 · 无原件</span>
      </div>
    </template>
  </div>
</template>
