<script setup lang="ts">
import BizButton from "@/components/BizButton.vue";

/** 居中确认弹窗单源（红线 B3）：替代 uni.showModal。按钮顺序内建死「取消左、确认右」，
 *  <p><b>钦定样板 (仓根模板映射表引用)</b>: 居中确认照此，禁 uni.showModal。</p>
 *  遮罩不关闭（对齐 web 红线 F1）；需要输入框等自定义内容走默认插槽。
 *  z-index 880 高于 OaSheet(850)：确认弹窗可从弹层动作之上再叠。 */
const props = withDefaults(
  defineProps<{
    show: boolean;
    title: string;
    /** 纯文本内容；传了默认插槽时忽略 */
    content?: string;
    confirmText?: string;
    cancelText?: string;
    /** 危险操作（终止/停用/驳回类）确认钮走 danger 款 */
    danger?: boolean;
    loading?: boolean;
  }>(),
  { content: "", confirmText: "确定", cancelText: "取消", danger: false, loading: false },
);

const emit = defineEmits<{ "update:show": [value: boolean]; confirm: [] }>();

function close(): void {
  emit("update:show", false);
}
</script>

<template>
  <wd-popup
    :model-value="props.show"
    position="center"
    custom-class="oa-dialog"
    :close-on-click-modal="false"
    :z-index="880"
    @update:model-value="close"
  >
    <view class="dlg">
      <text class="dlg__title">{{ props.title }}</text>
      <view class="dlg__body">
        <slot>
          <text class="dlg__content">{{ props.content }}</text>
        </slot>
      </view>
      <view class="dlg__foot">
        <BizButton variant="plain" block class="dlg__btn" @click="close">{{ props.cancelText }}</BizButton>
        <BizButton
          :variant="props.danger ? 'danger' : 'primary'"
          block
          class="dlg__btn"
          :loading="props.loading"
          @click="emit('confirm')"
        >
          {{ props.confirmText }}
        </BizButton>
      </view>
    </view>
  </wd-popup>
</template>

<style scoped>
.dlg {
  width: 600rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  padding: 36rpx 32rpx 32rpx;
}

.dlg__title {
  display: block;
  font-size: 32rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.dlg__body {
  margin-top: 20rpx;
}

.dlg__content {
  display: block;
  font-size: 28rpx;
  line-height: 1.6;
  color: var(--oa-color-text-secondary);
}

.dlg__foot {
  display: flex;
  gap: 20rpx;
  margin-top: 32rpx;
}

.dlg__btn {
  flex: 1;
}
</style>
