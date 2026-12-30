<script setup lang="ts">
// 变更留痕页签 — 对照 docs/shots/ref-project-tab-变更留痕.png (只读列表, 倒序)
// 2026-11-18 刀2c: 无表格无动作, 只读卡自拼 p-[18px] 内距归 card-pad 单档, 不引入 ListPane。
import type { Project } from '@/data/projects'

defineProps<{ project: Project }>()
</script>

<template>
  <div class="card card-pad">
    <div class="text-[13.5px] font-bold text-ink">
      变更留痕
    </div>
    <div class="mt-3 divide-y divide-line">
      <div
        v-for="(l, i) in project.logs"
        :key="i"
        class="flex flex-wrap items-center gap-x-2 py-[11px] text-[13px]"
      >
        <span class="badge plain">{{ l.act }}</span>
        <span class="text-ink">{{ l.detail }}</span>
        <span class="text-ink-3">{{ l.at }} · {{ l.who }}</span>
      </div>
      <div
        v-if="!project.logs.length"
        class="py-6 text-center text-[12.5px] text-ink-3"
      >
        暂无变更记录
      </div>
    </div>
  </div>
</template>
