/** 计价展示纯函数（app 计价只读 tab）：数据形状对齐 server ProjectRowView——
 *  pricing = 客户侧计价行（supplier_id IS NULL），parties[].items[].ranges = 供应商侧条目与价格区间。
 *  掩码口径（web ProjPricingTab 同源）：ap/ar 无权时后端 fieldAcl 整键删 → undefined；null/空 = 价未定。 */

import { decMul, decText, parseDec } from "@/biz/decimal";

export interface PricingLine {
  type?: string;
  unit?: string;
  stage?: string;
  est?: unknown;
  done?: unknown;
  people?: number;
  ap?: unknown;
  ar?: unknown;
}

export interface PriceRange {
  ap?: unknown;
  ar?: unknown;
  from?: string;
  to?: string;
  note?: string;
}

export interface PartyItem {
  /** 组合行 id（V297 三级模型；缺键 = legacy 投影行，回退旧三键） */
  comboId?: string;
  type?: string;
  unit?: string;
  stage?: string;
  done?: unknown;
  people?: number;
  ap?: unknown;
  ranges?: PriceRange[];
}

export interface Party {
  sup?: string;
  supAccount?: boolean;
  items?: PartyItem[];
}

export interface ProjectPricingSource {
  pricingRows?: Array<{
    disabled?: boolean;
    stages?: Array<{
      comboId?: string;
      ap?: unknown;
      details?: Array<{ id?: string; comboId?: string; ap?: unknown; disabled?: boolean; available?: boolean }>;
    }>;
  }>;
  lines?: Array<{
    combos?: Array<{ id?: string; ap?: unknown }>;
  }>;
}

/** 执行计价明细有效可用性 (ticket 02 模型): 父客户计价行未停用 AND 明细自身未停用; 未命中老数据视为可用 */
export function comboAvailable(project: ProjectPricingSource | null | undefined, comboId?: string): boolean {
  if (!project || !comboId) return true;
  for (const r of project.pricingRows ?? []) {
    for (const s of r.stages ?? []) {
      for (const d of s.details ?? []) {
        if (d.id === comboId || d.comboId === comboId) {
          return r.disabled !== true && d.disabled !== true && d.available !== false;
        }
      }
    }
  }
  return true;
}

/** 执行计价明细的项目执行参考价 (供应商无当期价时的第二预填源, 与 web projectRefPriceOf 同口径) */
export function projectRefPriceOf(project: ProjectPricingSource | null | undefined, comboId?: string): number | null {
  if (!project || !comboId) return null;
  for (const r of project.pricingRows ?? []) {
    for (const s of r.stages ?? []) {
      for (const d of s.details ?? []) {
        if ((d.id === comboId || d.comboId === comboId) && d.ap !== "" && d.ap != null) {
          const n = Number(d.ap);
          return Number.isFinite(n) ? n : null;
        }
      }
      if (s.comboId === comboId && s.ap !== "" && s.ap != null) {
        const n = Number(s.ap);
        return Number.isFinite(n) ? n : null;
      }
    }
  }
  for (const l of project.lines ?? []) {
    for (const c of l.combos ?? []) {
      if (c.id === comboId && c.ap !== "" && c.ap != null) {
        const n = Number(c.ap);
        return Number.isFinite(n) ? n : null;
      }
    }
  }
  return null;
}

/** 价文本：undefined = 无权掩码显示「——」；null/空 = 价未定；数字照显（web 同口径）。 */
export function priceText(v: unknown): string {
  if (v === undefined) return "——";
  if (v == null || v === "") return "价未定";
  return String(v);
}

/** 量文本：null/空显示 —。 */
export function qtyText(v: unknown): string {
  return v == null || v === "" ? "—" : String(v);
}

/** 计价组合键 type × unit × stage（缺键提示，server PRJ-0029 三键必填口径兜底显示）。 */
export function comboText(line: { type?: string; unit?: string; stage?: string }): string {
  const parts = [line.type, line.unit, line.stage].filter((s) => s != null && s !== "");
  return parts.length > 0 ? parts.join(" · ") : "组合未填全";
}

/** 区间摘要：ranges 空 = legacy 长期一口价；否则「MM-DD~MM-DD 执行价」逐档拼接。 */
export function rangesText(ranges: PriceRange[] | undefined): string {
  const list = ranges ?? [];
  if (list.length === 0) return "长期一口价";
  return list.map((r) => `${shortDay(r.from)}~${shortDay(r.to)} ${priceText(r.ap)}`).join("；");
}

function shortDay(d?: string): string {
  return typeof d === "string" && d.length >= 10 ? d.slice(5) : (d ?? "");
}

/** 日报/结算组合池：项目计价行 (type,unit,stage) 三键去重（2026-10-29 口径升级：组合带环节，
 *  与 server assertCombosInSelf 三键同源；缺 type/unit 任一不入池，stage 空串是合法键值 ——
 *  legacy 计价行环节留空的照常入池）。 */
export function dailyComboPool(
  pricing: PricingLine[],
): { type: string; unit: string; stage: string }[] {
  const seen = new Set<string>();
  const out: { type: string; unit: string; stage: string }[] = [];
  for (const l of pricing) {
    const type = (l.type ?? "").trim();
    const unit = (l.unit ?? "").trim();
    if (type === "" || unit === "") continue;
    const c = { type, unit, stage: (l.stage ?? "").trim() };
    const key = comboKey(c);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(c);
  }
  return out;
}

/** 结算申请组合条目（池内一条 = 一个组合行）：key 优先组合行 id，缺键回退旧三键。 */
export interface ComboEntry {
  key: string;
  comboId?: string;
  type: string;
  unit: string;
  stage: string;
  item: PartyItem;
}

/** 结算申请组合池（网页 comboKeyOf 同源）：同 type/unit/stage 不同 comboId 各成一条；
 *  缺 type/unit 任一不入池，stage 空串是合法键值（legacy 计价行环节留空的照常入池）；
 *  传入项目详情时按有效可用性过滤停用明细/父行。 */
export function partyComboPool(items: PartyItem[], project?: ProjectPricingSource | null): ComboEntry[] {
  const seen = new Set<string>();
  const out: ComboEntry[] = [];
  for (const it of items) {
    if (!comboAvailable(project, it.comboId)) continue;
    const type = (it.type ?? "").trim();
    const unit = (it.unit ?? "").trim();
    if (type === "" || unit === "") continue;
    const comboId = (it.comboId ?? "").trim();
    const c = { type, unit, stage: (it.stage ?? "").trim(), ...(comboId === "" ? {} : { comboId }) };
    const key = comboKey(c);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ key, ...c, item: it });
  }
  return out;
}

/** 组合选择器选项值（有 comboId 认 comboId，缺键回退旧三键 type|unit|stage，与 server
 *  SettlePricingGate 的 legacy 回退键同口径）；预填旧行不在池里也照拼（校验逐行点名）。 */
export function comboKey(c: { comboId?: string; type: string; unit: string; stage?: string }): string {
  const id = (c.comboId ?? "").trim();
  return id !== "" ? id : `${c.type}|${c.unit}|${c.stage ?? ""}`;
}

export function comboLabel(c: { type: string; unit: string; stage?: string }): string {
  return comboText(c);
}

/** 选择器值拆回 type/unit/stage（两段以下 = 旧两键键或脏值：缺的键落空串让校验点名）。 */
export function comboSplit(key: string): { type: string; unit: string; stage: string } {
  const parts = key.split("|");
  return { type: parts[0] ?? "", unit: parts[1] ?? "", stage: parts[2] ?? "" };
}

/* ── 结算周期月取价（web biz/pricing.ts 同源移植，区间唯一价源）──
 *  区间闭区间、日粒度，与自然月有重叠即命中；跨两档取覆盖天数最多者；
 *  无区间的 legacy 条目按 flat ap 长期有效读；有区间未命中 = null（价未定，不是 0）。 */

function monthLastDay(ym: string): string {
  const parts = ym.split("-").map(Number);
  const y = parts[0] || 0;
  const m = parts[1] || 0;
  if (!y || !m) return "";
  return `${ym}-${String(new Date(y, m, 0).getDate()).padStart(2, "0")}`;
}

function rangesOfMonth(item: PartyItem, ym: string): PriceRange[] {
  if (!/^\d{4}-\d{2}$/.test(ym)) return [];
  const first = `${ym}-01`;
  const last = monthLastDay(ym);
  const rs = (item.ranges ?? []).filter(Boolean).slice();
  const list = rs.length
    ? rs.sort((a, b) => String(a.from).localeCompare(String(b.from)))
    : item.ap == null
      ? []
      : [{ ap: item.ap, ar: null, from: "1970-01-01", to: "2099-12-31" }];
  return list.filter((rg) => (rg.from ?? "") <= last && (rg.to ?? "") >= first);
}

function rangeDaysInMonth(rg: PriceRange, ym: string): number {
  const first = `${ym}-01`;
  const last = monthLastDay(ym);
  if (!first || !last || !rg.from || !rg.to) return 0;
  const start = rg.from > first ? rg.from : first;
  const end = rg.to < last ? rg.to : last;
  const a = Date.parse(`${start}T00:00:00`);
  const b = Date.parse(`${end}T00:00:00`);
  if (Number.isNaN(a) || Number.isNaN(b) || b < a) return 0;
  return Math.floor((b - a) / 86_400_000) + 1;
}

/** 结算周期月落价格区间的带出价；null = 价未定（组合占位用，不写 0）。 */
export function priceAtMonth(item: PartyItem, ym: string): number | null {
  const rs = rangesOfMonth(item, ym);
  const head = rs[0];
  if (!head) return null;
  const hit = rs.reduce((a, b) => (rangeDaysInMonth(b, ym) > rangeDaysInMonth(a, ym) ? b : a), head);
  return hit.ap == null ? null : Number(hit.ap);
}

/** 结算申请参考价优先级: 供应商适用区间价优先, 其次项目执行参考价, 均无返回 null (留空手填) */
export function comboRefPrice(
  project: ProjectPricingSource | null | undefined,
  item: PartyItem,
  ym: string,
): number | null {
  return priceAtMonth(item, ym) ?? projectRefPriceOf(project, item.comboId);
}

/** 表单自动填额 = 数量 × 单价，保留完整精度（不提前舍入，入账由 settleLine 单次 HALF_UP 取分）；任一侧空/非正 = 空串 */
export function autoAmount(qty: string, price: string): string {
  if (qty.trim() === "" || price.trim() === "") return "";
  const q = parseDec(qty);
  const p = parseDec(price);
  if (!q || !p || q.int <= 0n || p.int <= 0n) return "";
  return decText(decMul(q, p));
}
