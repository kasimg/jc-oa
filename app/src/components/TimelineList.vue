<script setup lang="ts">
export interface TimelineItem {
  title: string;
  time?: string;
  detail?: string;
  state?: "done" | "now" | "plain";
}

defineProps<{ items: TimelineItem[] }>();
</script>

<template>
  <view class="tl">
    <view v-for="(item, i) in items" :key="`${item.title}-${i}`" class="tl__item" :class="`tl__item--${item.state ?? 'plain'}`">
      <view class="tl__dot" />
      <view class="tl__body">
        <view class="tl__head">
          <text class="tl__title">{{ item.title }}</text>
          <text v-if="item.time" class="tl__time">{{ item.time }}</text>
        </view>
        <text v-if="item.detail" class="tl__detail">{{ item.detail }}</text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.tl {
  display: flex;
  flex-direction: column;
}

.tl__item {
  display: flex;
  gap: 20rpx;
  position: relative;
  padding-bottom: 28rpx;
}

.tl__item:last-child {
  padding-bottom: 4rpx;
}

/* 竖向连线：画在 item 左缘，末项不画。 */
.tl__item::before {
  content: "";
  position: absolute;
  left: 10rpx;
  top: 28rpx;
  bottom: 0;
  width: 2rpx;
  background-color: var(--oa-color-line);
}

.tl__item:last-child::before {
  display: none;
}

.tl__dot {
  width: 22rpx;
  height: 22rpx;
  border-radius: 50%;
  background-color: var(--oa-tint-neutral);
  flex: none;
  margin-top: 4rpx;
  position: relative;
  z-index: 1;
}

.tl__item--done .tl__dot {
  background-color: var(--oa-color-primary);
}

.tl__item--now .tl__dot {
  background-color: var(--oa-color-primary);
  box-shadow: 0 0 0 6rpx var(--oa-tint-primary);
}

.tl__body {
  flex: 1;
  min-width: 0;
}

.tl__head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16rpx;
}

.tl__title {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.tl__time {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}

.tl__detail {
  display: block;
  margin-top: 6rpx;
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>
