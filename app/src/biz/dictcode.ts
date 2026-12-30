/** 字典标识码规则（与 web biz/dict 同语义）：英文字母/数字/-/_，最长 32 位；快捷添加留空自动取两位号。 */
export const DICT_CODE_RE = /^[A-Za-z0-9_-]{1,32}$/;

/** 两位号取号器：01~99 跳过已用（去空白后精确比对），取满返回 null。 */
export function nextFreeDictCode(used: string[]): string | null {
  const taken = new Set(used.map((c) => c.trim()).filter((c) => c !== ""));
  for (let i = 1; i <= 99; i++) {
    const code = String(i).padStart(2, "0");
    if (!taken.has(code)) return code;
  }
  return null;
}
