<script setup lang="ts">
import { onLaunch } from "@dcloudio/uni-app";

import { setUnauthorizedHandler } from "@/api/http";
import { loginUrlFor } from "@/biz/loginRedirect";
import { handlePushMessage } from "@/data/push";
import "@/styles/tokens.css";

onLaunch(() => {
  setUnauthorizedHandler(() => {
    // 带上当前页路径与参数（2026-11-07 B6b 登录回跳）：重新登录后回到掉线前那一页；
    // reLaunch 会清栈，须先取末页
    const pages = getCurrentPages<{ options?: Record<string, unknown> }>();
    const current = pages[pages.length - 1];
    uni.reLaunch({ url: loginUrlFor(current?.route, current?.options) });
  });
  // 通知点击深链（热启直接回调；冷启由系统带 payload 走同一事件）
  uni.onPushMessage(handlePushMessage);
});
</script>

<style>
page {
  background-color: var(--oa-color-bg);
  color: var(--oa-color-text);
  font-size: 28rpx;
}

/* 必填星对齐（wot 默认 18px 星 + 4px margin 挤占文本位，有星/无星字段文本左缘错位）：
   星绝对定位到 label 列左缘的统一星位，字号与 label 文本一致；容器统一留星位，文本左缘全表单对齐。
   wd-textarea 自绘 label/required（不共用 input/cell 类），漏写会让备注行比其他行左移 26rpx
   （2026-10-29 结算表单对齐刀补齐）。 */
.wd-input__label,
.wd-cell__left,
.wd-textarea__label {
  padding-left: 26rpx;
}

.wd-input__required,
.wd-cell__required,
.wd-textarea__required {
  position: absolute;
  left: 2rpx;
  top: 50%;
  transform: translateY(-50%);
  font-size: 28rpx;
  line-height: 1;
  margin: 0;
}
</style>
