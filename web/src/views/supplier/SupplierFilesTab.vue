<script setup lang="ts">
import { computed } from 'vue'
import { Download, Eye } from 'lucide-vue-next'
import { downloadLink, previewLink } from '@/biz/preview'
import type { Supplier } from '@/data/suppliers'
import { fileSizeOfKb } from '@/utils/format'

const props = defineProps<{ rec: Supplier }>()

const FILE_GROUPS = [
  { key: 'licenseFiles', label: '营业执照' },
  { key: 'legalIdFrontFiles', label: '法人身份证·人像面' },
  { key: 'legalIdBackFiles', label: '法人身份证·国徽面' },
  { key: 'creditFiles', label: '信用报告' },
  { key: 'bases', label: '基地展示' },
  { key: 'otherFiles', label: '其他证件' },
] as const

const legacyFiles = computed(() => props.rec.legacyFiles ?? [])
</script>

<template>
  <div class="mt-4 flex flex-col gap-4">
    <div
      v-for="g in FILE_GROUPS"
      :key="g.key"
      class="card card-pad"
    >
      <div class="text-[15px] font-bold">
        {{ g.label }}（{{ rec[g.key].length }}）
      </div>
      <div
        v-if="!rec[g.key].length"
        class="mt-2 text-[12.5px] text-ink-3"
      >
        还没有上传
      </div>
      <div
        v-for="(file, i) in rec[g.key]"
        :key="i"
        class="mt-2 flex items-center gap-3 rounded-[9px] bg-panel-2 px-3 py-2.5 text-[12.5px]"
      >
        <span class="min-w-0 flex-1 truncate">{{ file.name }}</span>
        <span class="shrink-0 text-ink-3">{{ fileSizeOfKb(file.size) }}</span>
        <template v-if="downloadLink(file)">
          <a
            v-if="previewLink(file)"
            class="btn sm shrink-0"
            :href="previewLink(file)"
            target="_blank"
            rel="noopener"
          >
            <Eye class="h-[13px] w-[13px]" /> 预览
          </a>
          <a
            class="btn sm shrink-0"
            :href="downloadLink(file)"
            target="_blank"
            rel="noopener"
          >
            <Download class="h-[13px] w-[13px]" /> 下载
          </a>
        </template>
      </div>
    </div>
    <div
      v-if="legacyFiles.length"
      class="card card-pad"
    >
      <div class="text-[15px] font-bold">
        历史登记附件
      </div>
      <div
        v-for="(file, i) in legacyFiles"
        :key="i"
        class="mt-2 text-[12.5px] text-ink-2"
      >
        {{ file.name }}
      </div>
    </div>
  </div>
</template>
