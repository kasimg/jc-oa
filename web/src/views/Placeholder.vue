<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <div class="flex flex-col items-center justify-center gap-3 py-40 text-center">
    <div class="rounded bg-accent-soft px-4 py-1 text-sm text-accent">
      {{ String(route.meta.title ?? route.name) }}
    </div>
    <p class="text-lg font-medium">
      待克隆页面占位
    </p>
    <p class="text-sm text-ink-3">
      / {{ String(route.name) }}
    </p>
  </div>
</template>
