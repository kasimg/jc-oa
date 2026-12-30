<script setup lang="ts">
const emit = defineEmits<{ click: [] }>();
// 钦定样板 (仓根模板映射表引用): 列表行卡唯一容器照此，卡片令牌禁出 BizCard (红线 B8)。

defineProps<{ hover?: boolean }>();

function onClick(): void {
  emit("click");
}
</script>

<template>
  <view class="card" :hover-class="hover ? 'card--hover' : ''" :hover-start-time="40" @click="onClick">
    <slot />
  </view>
</template>

<style scoped>
/* 全 app 唯一的卡片容器：圆角/阴影/内距只在这里定义。 */
.card {
  background-color: var(--oa-color-surface);
  border-radius: var(--oa-radius-card);
  padding: var(--oa-space-card);
  box-shadow: var(--oa-shadow-card);
}

.card--hover {
  transform: scale(0.98);
  opacity: 0.92;
}
</style>
