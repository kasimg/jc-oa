<script setup lang="ts">
import { shallowRef } from "vue";

/** 悬浮动作钮单源（红线 B7）：全 app 悬浮圆钮只此一处，两套逻辑封顶——
 *  ① 详情动作：右下角竖排，主动作 ≤2 颗直出（main，主操作紧邻「…」上方），「…」贴屏角收更多（more）；
 *     点「…」其内容自屏角向左弹出横排一排，主钮与「…」位置恒定不动，再点「…」或遮罩收起，点菜单项先收面板再动作。
 *  ② 列表新增：单颗「＋」纯图标（text 传空串）。
 *  表单页禁用本组件（表单主按钮固定底部全宽）。审批「通过/驳回」语义规格与 ApprovalPair 同源（红线 B7 审批成对规格）。
 *  危险动作的二次确认由页面侧弹层负责，本组件不内嵌确认。 */
export interface FabAction {
  key: string;
  /** wd-icon 图标名（check/close/add/edit/more…） */
  icon: string;
  /** 圆钮内字签（≤2 字为宜）；空串 = 纯图标钮 */
  text: string;
  variant?: "primary" | "plain" | "danger" | "danger-plain";
  loading?: boolean;
  disabled?: boolean;
}

const props = withDefaults(defineProps<{ main: FabAction[]; more?: FabAction[] }>(), { more: () => [] });
const emit = defineEmits<{ act: [key: string] }>();

const moreOpen = shallowRef(false);

function tap(action: FabAction): void {
  if (action.disabled || action.loading) return;
  moreOpen.value = false;
  emit("act", action.key);
}

function tapMain(action: FabAction): void {
  moreOpen.value = false;
  tap(action);
}
</script>

<template>
  <view>
    <view v-if="moreOpen" class="fab__mask" @click="moreOpen = false" />
    <view class="fab">
      <view
        v-if="props.more.length > 0"
        class="fab__btn fab__btn--plain fab__toggle"
        :class="{ 'fab__btn--on': moreOpen }"
        hover-class="fab__btn--hover"
        :hover-start-time="40"
        @click="moreOpen = !moreOpen"
      >
        <wd-icon name="more" size="40rpx" />
      </view>
      <view
        v-for="a in props.main"
        :key="a.key"
        class="fab__btn"
        :class="[`fab__btn--${a.variant ?? 'primary'}`, { 'fab__btn--disabled': a.disabled }]"
        hover-class="fab__btn--hover"
        :hover-start-time="40"
        @click="tapMain(a)"
      >
        <wd-loading v-if="a.loading" :size="34" />
        <wd-icon v-else :name="a.icon" size="38rpx" />
        <text v-if="a.text !== ''" class="fab__text">{{ a.text }}</text>
      </view>
      <view v-if="props.more.length > 0 && moreOpen" class="fab__more-group">
        <view
          v-for="a in props.more"
          :key="a.key"
          class="fab__btn"
          :class="[`fab__btn--${a.variant ?? 'primary'}`, { 'fab__btn--disabled': a.disabled }]"
          hover-class="fab__btn--hover"
          :hover-start-time="40"
          @click="tap(a)"
        >
          <wd-icon :name="a.icon" size="38rpx" />
          <text v-if="a.text !== ''" class="fab__text">{{ a.text }}</text>
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.fab {
  position: fixed;
  right: 32rpx;
  bottom: calc(48rpx + env(safe-area-inset-bottom));
  z-index: 800;
  display: flex;
  /* DOM 先「…」后 main：竖排自下而上 = …贴屏角、main 向上叠；弹出组脱离文档流，主钮位置恒定 */
  flex-direction: column-reverse;
  align-items: center;
  gap: 20rpx;
}

.fab__mask {
  position: fixed;
  inset: 0;
  z-index: 790;
  background-color: rgba(16, 32, 46, 0.35);
}

.fab__more-group {
  position: absolute;
  right: calc(100% + 20rpx);
  bottom: 0;
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 20rpx;
}

.fab__btn {
  width: 104rpx;
  height: 104rpx;
  border-radius: 50%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2rpx;
}

.fab__btn--hover {
  transform: scale(0.94);
  opacity: 0.9;
}

.fab__btn--disabled {
  opacity: 0.5;
}

.fab__btn--primary {
  background-color: var(--oa-color-primary);
  box-shadow: var(--oa-shadow-cta);
  color: var(--oa-color-on-primary);
}

.fab__btn--danger {
  background-color: var(--oa-color-danger);
  box-shadow: 0 16rpx 40rpx rgba(224, 86, 74, 0.3);
  color: var(--oa-color-on-primary);
}

.fab__btn--plain {
  background-color: var(--oa-color-surface);
  border: 2rpx solid rgba(16, 128, 192, 0.3);
  box-shadow: var(--oa-shadow-card);
  color: var(--oa-color-primary);
}

.fab__btn--danger-plain {
  background-color: var(--oa-color-surface);
  border: 2rpx solid rgba(224, 86, 74, 0.35);
  box-shadow: var(--oa-shadow-card);
  color: var(--oa-color-danger-deep);
}

.fab__toggle {
  width: 88rpx;
  height: 88rpx;
}

.fab__toggle :deep(.wd-icon) {
  transition: transform 0.2s ease;
}

.fab__btn--on :deep(.wd-icon) {
  transform: rotate(90deg);
}

.fab__text {
  font-size: 20rpx;
  line-height: 1.1;
}

.fab__more-group .fab__btn :deep(.wd-icon),
.fab > .fab__btn :deep(.wd-icon) {
  flex-shrink: 0;
}
</style>
