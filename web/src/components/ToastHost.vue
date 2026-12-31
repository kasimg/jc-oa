<script setup lang="ts">
// 全局提示宿主：挂在 MainLayout/PortalLayout，用 stores/toast 的 toast() 触发；点一条即关一条。
// 浮层一律实底令牌 + 白字（红线：浮层禁用 *-soft 浅底，2026-10-20 拷问定稿）
import { dismiss, toasts } from '@/stores/toast'
import type { ToastKind } from '@/stores/toast'

const KIND_BG: Record<ToastKind, string> = {
  ok: 'bg-toast-ok',
  err: 'bg-toast-err',
  warn: 'bg-toast-warn',
  info: 'bg-toast-info',
}
</script>

<template>
  <div class="pointer-events-none fixed right-6 top-[64px] z-[var(--z-toast)] flex w-[min(92vw,380px)] flex-col gap-2">
    <div
      v-for="t in toasts"
      :key="t.id"
      class="pointer-events-auto cursor-pointer rounded-[10px] border border-white/20 px-4 py-2.5 text-[12.5px] font-semibold leading-[1.6] text-on-accent shadow-overlay"
      :class="KIND_BG[t.kind]"
      @click="dismiss(t.id)"
    >
      {{ t.msg }}
    </div>
  </div>
</template>
