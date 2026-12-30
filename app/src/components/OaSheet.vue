<script setup lang="ts">
/** 底部弹层壳单源（红线 B3）：标题栏 + 中间滚动区 + 底部按钮区固定。
 *  <p><b>钦定样板 (仓根模板映射表引用)</b>: 底部弹层照此，禁 uni.showModal 与裸 wd-popup 自拼。</p>
 *  表单再长也只滚中间，取消/保存按钮永远可见（日报弹层按钮被顶没的根治）；
 *  遮罩不关闭（对齐 web 红线 F1），关闭只走 ×/取消/确认。
 *  z-index 850 压过 BizFab(800)：弹层开着时 FAB 被遮罩盖住不可误触；
 *  弹层内的选择器要显式传更高 z-index（库默认 15 会沉到弹层之下）。 */
const props = withDefaults(
  defineProps<{
    show: boolean;
    title: string;
    /** 锁定 80vh（日报类多行表单）；默认随内容自适应、最高 80vh */
    tall?: boolean;
  }>(),
  { tall: false },
);

const emit = defineEmits<{ "update:show": [value: boolean] }>();

function close(): void {
  emit("update:show", false);
}
</script>

<template>
  <wd-popup
    :model-value="props.show"
    position="bottom"
    custom-class="oa-sheet"
    :close-on-click-modal="false"
    :z-index="850"
    @update:model-value="close"
  >
    <view class="sheet" :class="{ 'sheet--tall': props.tall }">
      <view class="sheet__head">
        <text class="sheet__title">{{ props.title }}</text>
        <view class="sheet__close" :hover-class="'sheet__close--hover'" :hover-start-time="40" @click="close">
          <wd-icon name="close" custom-class="sheet__close-icon" />
        </view>
      </view>
      <view class="sheet__body">
        <view class="sheet__body-in">
          <slot />
        </view>
      </view>
      <view class="sheet__foot">
        <slot name="footer" />
      </view>
    </view>
  </wd-popup>
</template>

<style scoped>
.sheet {
  display: flex;
  flex-direction: column;
  max-height: 80vh;
  background-color: var(--oa-color-surface);
  border-radius: var(--oa-radius-card) var(--oa-radius-card) 0 0;
}

.sheet--tall {
  height: 80vh;
}

.sheet__head {
  flex: none;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 28rpx 28rpx 12rpx;
}

.sheet__title {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.sheet__close {
  padding: 8rpx;
}

.sheet__close--hover {
  opacity: 0.6;
}

.sheet__close-icon {
  font-size: 36rpx;
  color: var(--oa-color-text-disabled);
}

.sheet__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.sheet__body-in {
  padding: 8rpx 28rpx 16rpx;
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.sheet__foot {
  flex: none;
  display: flex;
  gap: 20rpx;
  padding: 20rpx 28rpx calc(20rpx + env(safe-area-inset-bottom));
  border-top: 2rpx solid var(--oa-color-line);
  background-color: var(--oa-color-surface);
}
</style>
