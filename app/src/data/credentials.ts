/** 记住的登录凭据（拍板 Q2=③自动登录）：uni storage 明文存储，内部设备口径。
 *  「退出登录」不清账密、只压制本次自动登——冷启（模块重载）自动复位。 */

const KEY = "oa-remembered-login";

export interface RememberedLogin {
  account: string;
  password: string;
}

let autoLoginSuppressed = false;

export function loadRememberedLogin(): RememberedLogin | null {
  try {
    const raw = uni.getStorageSync(KEY);
    if (typeof raw !== "string" || raw === "") {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<RememberedLogin>;
    if (typeof parsed.account === "string" && parsed.account !== "" && typeof parsed.password === "string" && parsed.password !== "") {
      return { account: parsed.account, password: parsed.password };
    }
    return null;
  } catch {
    return null;
  }
}

export function saveRememberedLogin(login: RememberedLogin): void {
  try {
    uni.setStorageSync(KEY, JSON.stringify(login));
  } catch {
    // 存储异常不拦登录主流程（下次冷启只是要重新输密码）
  }
}

export function clearRememberedLogin(): void {
  try {
    uni.removeStorageSync(KEY);
  } catch {
    // 存储异常不拦登出/登录主流程
  }
}

/** 「退出登录」后停驻登录页用：压制自动登，直到下次手动登录成功。 */
export function suppressAutoLogin(): void {
  autoLoginSuppressed = true;
}

export function isAutoLoginSuppressed(): boolean {
  return autoLoginSuppressed;
}

export function resetAutoLoginSuppress(): void {
  autoLoginSuppressed = false;
}
