<script setup lang="ts">
// 域级换水失败警示条 (上线线 L23 换水失败显式化): 该域 boot 失败才渲染 —— 真轨初始空后
// 页面不再回落种子, 失败必须显式说出来并给重试入口; 重试落位 (hydrate 成功清 BOOT_ERRORS) 即消失。
// retry 由页面传 (各域 ensureX 不同, 本组件不 import 域模块 —— helpers 零业务知识纪律的延伸)。
// §14 收编 (2026-11-16): 渲染走展示件 Banner, 本件只剩 BOOT_ERRORS 读取 + retry 注入的语义薄壳。
import { computed } from 'vue'
import Banner from '@/components/Banner.vue'
import { BOOT_ERRORS } from '@/data/helpers'

const props = defineProps<{ tag: string; retry: () => void }>()
const msg = computed(() => BOOT_ERRORS[props.tag] ?? '')
</script>

<template>
  <Banner
    v-if="msg"
    tone="down"
  >
    数据加载失败：{{ msg }}
    <template #actions>
      <button
        class="btn xs"
        type="button"
        @click="retry"
      >
        重试
      </button>
    </template>
  </Banner>
</template>
