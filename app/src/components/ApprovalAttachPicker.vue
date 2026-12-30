<script setup lang="ts">
import { computed } from "vue";

import BizButton from "@/components/BizButton.vue";
import { ATTACH_MAX, attachSize, type ApprovalAttachFile } from "@/biz/approval";

/** 审批附件选择卡（app 形态；模板候选）：纯 UI 件 —— 缩略列表（名称/大小/移除）+ 添加按钮 +
 *  上传中态。选图与上传 IO 在页面（A7：components 禁 import data 域模块），本件只 emit pick。
 *  v-model = 附件元数据数组（七键形状，biz/approval 单源）。 */
const props = withDefaults(
  defineProps<{
    modelValue: ApprovalAttachFile[];
    /** 上传进行中（页面持有；按钮转「上传中…」并禁点） */
    uploading?: boolean;
    /** 个数上限（自定义型模板 attach 控件可配 maxFiles；缺省全局 10） */
    max?: number;
    /** 区块标签（照 web 词面；自定义型按控件配置出名字/必传） */
    label?: string;
  }>(),
  { uploading: false, max: ATTACH_MAX, label: "" },
);

const emit = defineEmits<{ "update:modelValue": [value: ApprovalAttachFile[]]; pick: []; preview: [path: string] }>();

const full = computed(() => props.modelValue.length >= props.max);
const labelText = computed(() =>
  props.label === "" ? `附件（可空，至多 ${props.max} 个）` : props.label,
);

function removeAttach(id: string): void {
  emit("update:modelValue", props.modelValue.filter((a) => a.id !== id));
}
</script>

<template>
  <view class="aap">
    <view class="aap__head">
      <text class="aap__label">{{ labelText }}</text>
      <BizButton
        variant="plain"
        size="small"
        :disabled="uploading || full"
        @click="emit('pick')"
      >
        {{ uploading ? "上传中…" : full ? "附件已满" : "拍照 / 相册添加" }}
      </BizButton>
    </view>
    <view v-for="a in modelValue" :key="a.id" class="aap__row">
      <text class="aap__name">{{ a.name }}</text>
      <text class="aap__size">{{ attachSize(a.size) }}</text>
      <text class="aap__pv" @click="emit('preview', a.path)">预览</text>
      <text class="aap__x" @click="removeAttach(a.id)">移除</text>
    </view>
  </view>
</template>

<style scoped>
.aap {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.aap__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.aap__label {
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.aap__row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.aap__name {
  flex: 1;
  min-width: 0;
  font-size: 25rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.aap__size {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.aap__pv {
  font-size: 24rpx;
  color: var(--oa-color-primary);
}

.aap__x {
  font-size: 24rpx;
  color: var(--oa-color-danger);
}
</style>
