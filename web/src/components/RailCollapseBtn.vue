<script setup lang="ts">
// 顶栏最左侧侧边栏折叠/展开图标钮（主站 MainLayout 与供应商门户 PortalLayout 共用）
import { PanelLeftClose, PanelLeftOpen } from 'lucide-vue-next'

defineProps<{ railHidden: boolean }>()
defineEmits<{ toggle: [] }>()
</script>

<template>
  <button
    type="button"
    class="icon-btn shrink-0"
    :aria-label="railHidden ? '展开侧边栏' : '折叠侧边栏'"
    :aria-expanded="!railHidden"
    data-test="rail-collapse-btn"
    @click="$emit('toggle')"
  >
    <PanelLeftOpen v-if="railHidden" />
    <PanelLeftClose v-else />
  </button>
</template>
