<script setup lang="ts">
defineProps<{ title: string }>();
</script>

<template>
  <view class="sec">
    <view class="sec__bar" />
    <text class="sec__title">{{ title }}</text>
    <slot />
  </view>
</template>

<style scoped>
.sec {
  display: flex;
  align-items: center;
  gap: 12rpx;
  margin: 28rpx 4rpx 16rpx;
}

.sec__bar {
  width: 8rpx;
  height: 26rpx;
  border-radius: var(--oa-radius-pill);
  background: var(--oa-grad-primary);
}

.sec__title {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text-secondary);
}
</style>
