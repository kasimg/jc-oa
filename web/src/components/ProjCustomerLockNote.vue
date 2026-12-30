<script setup lang="ts">
import { computed } from 'vue'
import { CUSTOMER_LOCK_FALLBACK_REASON, CUSTOMER_LOCK_GUIDE_TEXT } from '@/biz/proj'
import type { Project } from '@/data/projects'
const props = defineProps<{ project: Project | null }>()
const reasonsText = computed(() => (props.project?.customerLockReasons ?? []).join('、') || CUSTOMER_LOCK_FALLBACK_REASON)
const guideText = computed(() => props.project?.customerChangeGuide || CUSTOMER_LOCK_GUIDE_TEXT)
</script>

<template>
  <div
    v-if="project?.customerLocked"
    class="mt-1.5 rounded-md border border-line bg-panel-2 p-2.5 text-[12px] leading-5 text-ink-2"
  >
    <div class="font-semibold text-down">
      所属客户已锁定：{{ reasonsText }}
    </div>
    <div class="mt-1">
      {{ guideText }}
    </div>
  </div>
</template>
