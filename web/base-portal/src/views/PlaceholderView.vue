<script setup lang="ts">
// 基地门户后续工单占位视图
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { findNavItem } from '../nav'

const route = useRoute()
const navItem = computed(() => findNavItem(String(route.meta.navKey ?? '')))
</script>

<template>
  <div class="flex h-full w-full items-center justify-center p-6">
    <div class="max-w-md rounded-xl border border-line bg-bg p-6 text-center shadow-card">
      <div class="mb-2 text-[15px] font-semibold text-ink">
        {{ navItem?.label ?? '功能建设中' }}
      </div>
      <p class="text-[12.5px] leading-relaxed text-ink-3">
        当前模块将在基地门户后续工单中陆续上线。您可先在「财务与人事 / 基地花名册」体验独立门户壳、基地隔离与公共网格组件。
      </p>
    </div>
  </div>
</template>
