<script setup lang="ts">
// 工作汇报详情抽屉 (我的/我收到的/部门/全员四视图共用只读件):
// 纯台账无动作 —— 没有审批, 也没有删除; 附件双钮走 biz/preview 单源直链。
import { Paperclip } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { downloadLink, previewLink } from '@/biz/preview'
import { attachSizeText, type WorkReportRow } from '@/data/report'

const open = defineModel<boolean>('open', { default: false })
defineProps<{ row: WorkReportRow | null }>()
</script>

<template>
  <Drawer
    :open="open"
    module="personal"
    :title="row ? `${row.periodDate} 的工作汇报` : '工作汇报'"
    size="md"
    @close="open = false"
  >
    <div
      v-if="row"
      class="space-y-5"
    >
      <div class="flex items-center justify-between text-[12.5px] text-ink-3">
        <span>提交人：{{ row.reporterName || '—' }}</span>
        <span>更新于 {{ row.updatedAt || '—' }}</span>
      </div>
      <div>
        <div class="mb-1 text-[12.5px] font-semibold text-ink">
          今日工作
        </div>
        <p class="whitespace-pre-wrap rounded-[8px] bg-panel px-3 py-2 text-[13px] text-ink-2">
          {{ row.today || '—' }}
        </p>
      </div>
      <div>
        <div class="mb-1 text-[12.5px] font-semibold text-ink">
          明日计划
        </div>
        <p class="whitespace-pre-wrap rounded-[8px] bg-panel px-3 py-2 text-[13px] text-ink-2">
          {{ row.plan || '—' }}
        </p>
      </div>
      <div>
        <div class="mb-1 text-[12.5px] font-semibold text-ink">
          其他事项
        </div>
        <p class="whitespace-pre-wrap rounded-[8px] bg-panel px-3 py-2 text-[13px] text-ink-2">
          {{ row.others || '—' }}
        </p>
      </div>
      <div>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          汇报给
        </div>
        <div class="flex flex-wrap gap-1">
          <span
            v-for="u in row.receivers"
            :key="u.id"
            class="tag-chip"
          >{{ u.name }}</span>
          <span
            v-if="!row.receivers.length"
            class="text-[12px] text-ink-3"
          >—</span>
        </div>
      </div>
      <div v-if="row.attachments.length">
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          附件（{{ row.attachments.length }}）
        </div>
        <ul class="space-y-1.5">
          <li
            v-for="a in row.attachments"
            :key="a.path"
            class="flex items-center justify-between gap-3 text-[12.5px]"
          >
            <span class="min-w-0 truncate text-ink"><Paperclip class="mr-1 inline h-3 w-3 text-ink-3" />{{ a.name }}</span>
            <span class="flex shrink-0 items-center gap-2">
              <span class="text-[11.5px] text-ink-3">{{ attachSizeText(a.size) }} · {{ a.by || row.reporterName }}</span>
              <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」, 不可预览仅「下载」 -->
              <span class="flex shrink-0 items-center gap-1">
                <a
                  v-if="previewLink(a)"
                  class="btn sm"
                  :href="previewLink(a)"
                  target="_blank"
                  rel="noopener"
                >预览</a>
                <a
                  v-if="downloadLink(a)"
                  class="btn sm"
                  :href="downloadLink(a)"
                  target="_blank"
                  rel="noopener"
                >下载</a>
              </span>
            </span>
          </li>
        </ul>
      </div>
    </div>
  </Drawer>
</template>