<script setup lang="ts">
// 发起页链路预览 (审批解耦刀): 模板配齐时回显「谁审批 → 抄给谁」, 配了就看得见。
// 纯展示件 —— 树解算单源在 data 层 resolveFlowPreview, 本件只拼 chips;
// 条件分支含判不了维 (部门/小时) 时按兜底列展示, conditional 注记声明以服务端命中为准。
import { ArrowRight } from 'lucide-vue-next'
import type { ApprovalFlowPreview } from '@/data/approval'

defineProps<{ preview: ApprovalFlowPreview }>()
</script>

<template>
  <div class="rounded-[10px] border border-line bg-panel-2/50 px-3.5 py-3">
    <p class="text-[12px] font-semibold text-ink-2">
      审批链预览
    </p>
    <div
      v-if="preview.segments.length"
      class="mt-2 flex flex-wrap items-center gap-1.5"
    >
      <template
        v-for="(seg, i) in preview.segments"
        :key="i"
      >
        <ArrowRight
          v-if="i"
          class="h-3 w-3 text-ink-3"
        />
        <span
          class="rounded-full border px-2.5 py-1 text-[11.5px]"
          :class="seg.kind === 'cc' ? 'border-up/30 bg-up-soft text-up' : 'border-accent/30 bg-accent-soft text-accent'"
        >{{ seg.kind === 'cc' ? '抄送' : '审批' }} · {{ seg.names.join('、') }}</span>
      </template>
    </div>
    <p
      v-else
      class="mt-1.5 text-[11.5px] text-ink-3"
    >
      该流程暂未配节点
    </p>
    <p
      v-if="preview.conditional"
      class="mt-1.5 text-[11.5px] text-ink-3"
    >
      流程含条件分支，实际审批链以提交时命中为准
    </p>
  </div>
</template>
