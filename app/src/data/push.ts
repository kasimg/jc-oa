import { apiPost } from "@/api/http";
import { appRouteOf, linkOfPayload, TAB_PAGES } from "@/biz/deeplink";
import { showHint } from "@/data/feedback";
import { EP } from "@/data/endpoints";

/** 推送客户端接线：登录后 bind、登出 unbind、通知点击深链。全部 fire-and-forget，失败不打扰用户。 */

/** 推送=业务数据变更信号：页面订阅此事件强拉（前台实时同步；后台收不到推送，靠 onShow 强拉兜底）。 */
export const DATA_CHANGED_EVENT = "oa:data-changed";

let lastCid = "";

function platform(): string {
  const info = uni.getSystemInfoSync();
  return info.platform ?? "";
}

/** CID 只在 App 运行时存在（H5 无推送），拿不到就静默放弃。 */
function clientId(): Promise<string> {
  return new Promise((resolve, reject) => {
    const fn = (uni as unknown as Record<string, unknown>).getPushClientId;
    if (typeof fn !== "function") {
      reject(new Error("当前平台不支持推送"));
      return;
    }
    (fn as (opt: { success: (res: { cid: string }) => void; fail: (err: Error) => void }) => void)({
      success: (res) => resolve(res.cid),
      fail: (err) => reject(err instanceof Error ? err : new Error("获取推送标识失败")),
    });
  });
}

export function bindPush(): void {
  clientId()
    .then((cid) => {
      lastCid = cid;
      return apiPost(EP.push.bind, { cid, platform: platform() });
    })
    .catch(() => {
      // 推送绑定失败不拦登录流程（离线通道未开通时属预期）
    });
}

export function unbindPush(): void {
  if (lastCid === "") return;
  const cid = lastCid;
  lastCid = "";
  apiPost(EP.push.unbind, { cid }).catch(() => {
    // 登出解绑失败不拦登出
  });
}

/** 通知点击 / 站内信 link 统一跳转：tab 页 switchTab，其余 navigateTo；映射不到提示去网页端。 */
export function openLink(link: string): void {
  const route = appRouteOf(link);
  if (route === "") {
    showHint("该消息请在网页端查看");
    return;
  }
  const path = route.split("?")[0] ?? route;
  if (TAB_PAGES.includes(path)) {
    uni.switchTab({ url: path });
    return;
  }
  uni.navigateTo({ url: route });
}

/** Android 高重要性通知渠道: heads-up 横幅要求 importance=4(HIGH); 渠道创建后档位不可改, id 带版本便于将来调档。 */
const ANDROID_CHANNEL_ID = "jc_oa_push_high_v1";
let androidChannelReady = false;
let notifySeq = 1000;

// plus.android 是运行时动态桥 (无静态类型, 仅 App 端存在), 豁免登记
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function plusBridge(): any {
  return (globalThis as Record<string, unknown>).plus ?? null;
}

/** 幂等建高重要性渠道; 非 App 端/桥异常静默降级 (返回 false 不渲染)。 */
function ensureAndroidChannel(): boolean {
  if (androidChannelReady) return true;
  try {
    const p = plusBridge();
    if (!p) return false;
    const main = p.android.runtimeMainActivity();
    const contextCls = p.android.importClass("android.content.Context");
    const nm = main.getSystemService(contextCls.NOTIFICATION_SERVICE);
    p.android.importClass(nm); // getSystemService 返回的现成对象须导入类才有方法表 (new 出来的不用)
    const channelCls = p.android.importClass("android.app.NotificationChannel");
    nm.createNotificationChannel(new channelCls(ANDROID_CHANNEL_ID, "消息通知", 4));
    androidChannelReady = true;
    return true;
  } catch {
    return false;
  }
}

/** 本地系统通知(横幅): 点击仅恢复 app (深链走消息中心); 渲染失败静默不打扰。 */
function renderLocalNotification(title: string, content: string): void {
  if (!ensureAndroidChannel()) return;
  try {
    const p = plusBridge();
    const main = p.android.runtimeMainActivity();
    const contextCls = p.android.importClass("android.content.Context");
    const nm = main.getSystemService(contextCls.NOTIFICATION_SERVICE);
    p.android.importClass(nm); // 同上: 现成对象须导入类
    const builderCls = p.android.importClass("android.app.Notification$Builder");
    const builder = new builderCls(main, ANDROID_CHANNEL_ID);
    builder.setContentTitle(title);
    builder.setContentText(content);
    // app 内资源 id 经 plus 桥读不到 (public 字段映射不稳, 系统会静默拒收无 smallIcon 的通知), 用 AOSP 内置图标
    const sysDrawable = p.android.importClass("android.R$drawable");
    builder.setSmallIcon(sysDrawable.ic_dialog_info);
    builder.setAutoCancel(true);
    const intentCls = p.android.importClass("android.content.Intent");
    const openApp = new intentCls(main, main.getClass());
    const pendingCls = p.android.importClass("android.app.PendingIntent");
    builder.setContentIntent(pendingCls.getActivity(main, 0, openApp, 0x02000000));
    nm.notify(++notifySeq, builder.build());
  } catch {
    // 横幅是增刊, 失败不抛
  }
}

/** uni.onPushMessage 处理器: 透传(receive)→本地高重要性通知+数据变更广播; 点击(click)→payload.link 深链。 */
export function handlePushMessage(msg: { type?: string; data?: unknown; payload?: unknown }): void {
  if (msg.type === "receive") {
    const data = (msg.data ?? {}) as { title?: string; content?: string };
    renderLocalNotification(data.title || "嘉创OA", data.content || "");
    uni.$emit(DATA_CHANGED_EVENT);
    return;
  }
  if (msg.type !== "click") return;
  const link = linkOfPayload(msg.payload);
  if (link !== "") openLink(link);
}
