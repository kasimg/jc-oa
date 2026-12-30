<script setup lang="ts">
// T3 分段控件 — 2026-10-26 三次拷问定的下划线签 (更早药丸签因与按钮同形已废) 于
// 2026-11-16 复审被本形态取代 (详见 docs/样式规范-全景.html §15): panel-2 圆角槽外壳,
// 激活签白底 + 卡片阴影浮起, 非激活 ink-3; badges: 待处理角标挂签右上。
import NotifyBadge from '@/components/NotifyBadge.vue'

defineProps<{ tabs: string[], badges?: (number | undefined)[] }>()
const model = defineModel<number>({ required: true })
</script>

<template>
  <div class="inline-flex rounded-[9px] bg-panel-2 p-[3px]">
    <button
      v-for="(tab, i) in tabs"
      :key="tab"
      class="relative cursor-pointer rounded-[7px] px-[14px] py-[4px] text-[13.5px] transition-colors"
      :class="i === model ? 'bg-bg font-semibold text-ink shadow-card' : 'text-ink-3 hover:text-ink'"
      @click="model = i"
    >
      {{ tab }}
      <!-- 角标抬层: 气泡压在 -right/-top 上, 不抬会被相邻签按钮的白底 (bg-bg) 盖住半截 (开票签先例) -->
      <NotifyBadge
        v-if="badges?.[i]"
        class="absolute -right-[7px] -top-[6px] z-2"
        :count="badges?.[i]"
      />
    </button>
  </div>
</template>
