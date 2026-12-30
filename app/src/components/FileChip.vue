<script setup lang="ts">
const props = defineProps<{ name: string; meta?: string }>();
const emit = defineEmits<{ tap: [] }>();

function extOf(name: string): string {
  const i = name.lastIndexOf(".");
  return i >= 0 ? name.slice(i + 1, i + 5).toUpperCase() : "文件";
}

function onTap(): void {
  emit("tap");
}
</script>

<template>
  <view class="file-chip" @click="onTap">
    <view class="file-chip__badge">
      <text class="file-chip__badge-text">{{ extOf(props.name) }}</text>
    </view>
    <view class="file-chip__body">
      <text class="file-chip__name">{{ props.name }}</text>
      <text v-if="props.meta" class="file-chip__meta">{{ props.meta }}</text>
    </view>
    <text class="file-chip__action">预览</text>
  </view>
</template>

<style scoped>
.file-chip {
  display: flex;
  align-items: center;
  gap: 20rpx;
  padding: 20rpx 0;
}

.file-chip__badge {
  width: 68rpx;
  height: 68rpx;
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-tint-danger);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.file-chip__badge-text {
  font-size: 20rpx;
  font-weight: 600;
  color: var(--oa-color-danger);
}

.file-chip__body {
  flex: 1;
  min-width: 0;
}

.file-chip__name {
  display: block;
  font-size: 26rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-chip__meta {
  display: block;
  margin-top: 4rpx;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.file-chip__action {
  font-size: 24rpx;
  font-weight: 500;
  color: var(--oa-color-primary);
  flex: none;
}
</style>
