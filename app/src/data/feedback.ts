/**
 * 提示唯一出口（红线 A6）：app 内 `uni.showToast` 只许出现在本文件，arch-guard 机拦。
 *  - submitWithToast：写动作——成功必有回执 toast（「已+动词+对象」句式），失败给出原因后原样上抛；
 *  - showHint：普通提示（校验未过、功能未上线、去网页端查看之类），无图标；
 *  - showFailure：带原因的失败提示（读取/上传/拍照失败），Error 非空 message 优先，否则兜底文案。
 *
 * <p>钦定样板 (仓根模板映射表引用): app 端写反馈唯一门面 —— 页面照 `pages/todo/todo.vue` 的
 * doConfirm 形态抄（`await submitWithToast(okText, action)` + 空 catch 注释 + finally 清 busy）。
 * 注意跨端极性不同: app 版 `(okText, action)` 失败**原样上抛**；web 版 `(action, okText)` 吞错返 boolean
 * —— 两端签名与语义相反, 禁止互抄。</p>
 */
export async function submitWithToast<T>(okText: string, action: () => Promise<T>): Promise<T> {
  try {
    const result = await action();
    uni.showToast({ title: okText, icon: "success" });
    return result;
  } catch (error) {
    showFailure(error, "操作失败");
    throw error;
  }
}

export function showHint(text: string): void {
  uni.showToast({ title: text, icon: "none" });
}

export function showFailure(error: unknown, fallback: string): void {
  showHint(error instanceof Error && error.message !== "" ? error.message : fallback);
}
