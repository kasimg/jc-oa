/** 展示格式化纯函数：金额/名单/日期文本的唯一口径。 */
import { moneyFormat } from "@/biz/money";

/** 金额文本：¥ + 千分位 + 两位小数（委托 biz/money 十进制公共模块）；空/非数给「—」（未填金额不是 0 元）。 */
export function moneyText(value: number | string | null | undefined): string {
  if (value == null || String(value).trim() === "") return "—";
  const text = moneyFormat(value, "—");
  return text === "—" ? text : `¥${text}`;
}

/** 名单读取（与 web utils/nameList 同口径）：数组优先，空则回落单值；都没有给空数组。 */
export function nameList(arr?: string[] | string | null, one?: string | null): string[] {
  if (Array.isArray(arr)) {
    const list = arr.map((v) => String(v).trim()).filter(Boolean);
    if (list.length > 0) return list;
  } else if (typeof arr === "string" && arr.trim() !== "") {
    return [arr.trim()];
  }
  return one != null && one.trim() !== "" ? [one.trim()] : [];
}

/** 名单展示：顿号连接；空名单给「未指定」。 */
export function nameText(names: string[]): string {
  return names.length > 0 ? names.join("、") : "未指定";
}

/** 任意展示值兜底：空串/undefined 给「—」。 */
export function displayOrDash(value: string | number | null | undefined): string {
  const s = String(value ?? "").trim();
  return s === "" ? "—" : s;
}

/** 应用版本号展示：versionName (versionCode)；缺 versionCode 只显 versionName，缺 versionName 给「—」。 */
export function appVersionText(versionName?: string | null, versionCode?: string | number | null): string {
  const name = String(versionName ?? "").trim();
  if (name === "") return "—";
  const code = String(versionCode ?? "").trim();
  return code === "" ? name : `${name} (${code})`;
}

/** 时间戳 → YYYY-MM-DD（日期选择器的回显与提交口径）。 */
export function dateText(ts: number): string {
  const d = new Date(ts);
  const p = (n: number): string => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** YYYY-MM-DD → 本地时区当日零点时间戳（dateText 的逆运算，日报按日期预填用）；格式不合法给 null。 */
export function parseDateText(s: string): number | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s.trim());
  if (m == null) return null;
  const ts = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])).getTime();
  return Number.isFinite(ts) ? ts : null;
}
