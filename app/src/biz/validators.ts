// 钦定样板 (仓根模板映射表引用): 表单校验单源照此 —— 必填/格式/聚合报错只写 biz/validators.ts, 组件内禁内联校验 (红线 C2)。

import { comboKey } from "./pricing";
import { parseDec } from "./decimal";
import { moneySum, settleLine } from "./money";

/** 登录可提交判据：账号去空白后非空且密码非空。 */
export function canSubmitLogin(username: string, password: string): boolean {
  return username.trim().length > 0 && password.length > 0;
}

/** 表单必填/完整性判定单源：视图只管把表单子集喂进来，聚合成一句「请填写：a、b」。 */
/** 后端才是闸（CustomerSaveRequest / ProjectPersonnelGuard / ProjectNameGuard / ProjectDailyService 的 PRJ-0035 段），
 *  这一层只让人不用点保存就知道缺了什么。入参全部结构化类型，biz 不 import data。 */

export interface InvoiceLike {
  title: string;
  taxNo: string;
  tel: string;
  bank: string;
  acct: string;
  addr: string;
  mail: string;
}

/** 开票信息行是否整条空白（空行放行不校验，也摈弃不落库）。收任意对象：所有字符串字段全空白即空白行。 */
export function invoiceIsBlank(i: object): boolean {
  const values = Object.values(i);
  return values.every((v) => typeof v !== "string" || v.trim() === "");
}

/** 客户主档缺失项（有序，与 web CustomerDrawer 同口径）：名称/代号/商务负责人恒必填
 *  （2026-10-28 口径收紧：缺商务负责人=业务错误，离职交接=「换成接手人」而非清空，
 *  server CUS-0011 同闸双侧）；开票行不在这查——成组与格式走 invoiceIssues
 *  （报错文案与 web/server 逐字同步，见下）。 */
export function customerMissing(d: { name: string; code: string; bizOwners?: string[] }): string[] {
  const missing: string[] = [];
  if (d.name.trim() === "") missing.push("客户名称");
  if (d.code.trim() === "") missing.push("客户代号");
  if ((d.bizOwners ?? []).filter((n) => n.trim() !== "").length === 0) {
    missing.push("商务负责人");
  }
  return missing;
}

/** 开票成组文案（web 同口径逐字同源：某行任一字段填了 → 该行「发票抬头 + 纳税人识别号」必填）。 */
export const INVOICE_GROUP_MSG = "开票信息可留空，填了就要「发票抬头 + 纳税人识别号」齐全";

/** 开票格式文案（三端同源：server CUS-0012 INVOICE_FORMAT / web CustomerDrawer toast 同一条）。 */
export const INVOICE_FORMAT_MSG =
  "开票信息格式不对：税号须为 18 位统一社会信用代码，银行账号须为 9-25 位数字，开票电话须为 5-20 位数字或横线";

/* 开票格式三件（正则与 server CustomerWriteService CUS-0012 逐字同式；空值一律放行）。 */
const RE_USCC = /^[0-9A-HJ-NPQRTUWXY]{18}$/;

export function isUscc(v: string): boolean {
  return RE_USCC.test(v);
}

export function isAcctNo(v: string): boolean {
  const d = v.replace(/\s/g, "");
  return /^\d+$/.test(d) && d.length >= 9 && d.length <= 25;
}

export function isInvoiceTel(v: string): boolean {
  return /^[0-9+-]{5,20}$/.test(v.replace(/\s/g, ""));
}

function invoiceFormatBroken(row: InvoiceLike): boolean {
  return (
    (row.taxNo.trim() !== "" && !isUscc(row.taxNo.trim())) ||
    (row.acct.trim() !== "" && !isAcctNo(row.acct.trim())) ||
    (row.tel.trim() !== "" && !isInvoiceTel(row.tel.trim()))
  );
}

/** 快照行比对（server CustomerMapping.sameInvoice 同口径：七键 trim 后逐键等值 = 一字未改）。 */
function sameInvoice(a: InvoiceLike, b: InvoiceLike): boolean {
  for (const k of ["title", "taxNo", "tel", "bank", "acct", "addr", "mail"] as const) {
    if (a[k].trim() !== b[k].trim()) return false;
  }
  return true;
}

/**
 * 开票行校验单源：成组（CUS-0003）在前、格式（CUS-0012）在后，返回第一条错误文案、空串=通过。
 * orig = 打开表单时的快照：同 index 一字未改的存量行不复查（原站有「只有抬头」脏数据，
 * 不豁免会卡死备注编辑，web CustomerDrawer / server assertInvoicesComplete 同口径）。
 * 新建传 null → 全量复查。
 */
export function invoiceIssues(submitted: InvoiceLike[], orig: InvoiceLike[] | null): string {
  for (let i = 0; i < submitted.length; i++) {
    const row = submitted[i]!;
    if (orig != null && i < orig.length && sameInvoice(orig[i]!, row)) continue;
    if (invoiceIsBlank(row)) continue;
    if (row.title.trim() === "" || row.taxNo.trim() === "") return INVOICE_GROUP_MSG;
    if (invoiceFormatBroken(row)) return INVOICE_FORMAT_MSG;
  }
  return "";
}

/** 项目基础信息缺失项（有序）：与 web projBaseMissing/后端 ProjectPersonnelGuard 同口径的必填五件。 */
export function projBaseMissing(d: {
  name: string;
  customer: string;
  pms: string[];
  bizOwners: string[];
  started: string;
}): string[] {
  const missing: string[] = [];
  if (d.name.trim() === "") missing.push("项目名称");
  if (d.customer.trim() === "") missing.push("客户");
  if (d.pms.filter((n) => n.trim() !== "").length === 0) missing.push("项目负责人");
  if (d.bizOwners.filter((n) => n.trim() !== "").length === 0) missing.push("商务负责人");
  if (d.started.trim() === "") missing.push("开始时间");
  return missing;
}

/** 换客户时商务负责人只保留仍在新客户名单里的交集 (至少一位由 projBaseMissing/服务端补选校验提醒)。
 *  customerOwners = null 表示缺客户目录: 保留原名单不误清。 */
export function bizOwnersForCustomer(current: string[], customerOwners: string[] | null): string[] {
  if (customerOwners === null) return current;
  const pool = new Set(customerOwners);
  return current.filter((n) => pool.has(n));
}

/** 客户对接人候选: 有目录时取目标客户名单 (空即无), 缺目录 (null) 时保留项目原对接人显示 */
export function contactsForCustomer(
  contacts: readonly { id: string; name: string }[] | null,
  fallback: readonly { id: string; name: string }[],
): { id: string; name: string }[] {
  return [...(contacts ?? fallback)];
}

/** 换客户解除旧关联提示 (文案与 web/src/biz/proj.ts 同源): 仅列服务端下发的可见单据 */
export interface CustomerUnlinkDoc {
  kind: string;
  code: string;
  name: string;
}

export const CUSTOMER_UNLINK_NOTICE =
  "更换所属客户后，将解除原客户关联单据与本项目的关联；原单据、原客户归属及历史保留，不会转给新客户。";

/** 所属客户锁定兜底文案与新建指引 (与 server ProjectConstants / web biz/proj 逐字同源) */
export const CUSTOMER_LOCK_FALLBACK_REASON = "项目已发生业务";
export const CUSTOMER_LOCK_GUIDE_TEXT =
  "如需为新客户开展业务，请新建项目；原项目继续保留历史工作与单据，供原客户继续结算与开票。";

export function customerUnlinkConsequence(docs: readonly CustomerUnlinkDoc[]): string {
  const items = docs
    .filter((d) => d.code.trim() !== "" || d.name.trim() !== "")
    .map((d) => {
      const label = d.kind === "inquiry" ? "询报价记录" : "合同";
      const code = d.code.trim();
      const name = d.name.trim();
      return `${label}${code !== "" ? ` ${code}` : ""}${name !== "" ? `（${name}）` : ""}`;
    });
  return items.length > 0 ? `${CUSTOMER_UNLINK_NOTICE}将解除：${items.join("；")}` : CUSTOMER_UNLINK_NOTICE;
}

/** 换客户保存前是否需弹确认: 仅原客户改变且存在关联单据时触发 */
export function needsCustomerUnlinkConfirm(
  originalCustomer: string,
  nextCustomer: string,
  hasLinks: boolean,
  docs: readonly CustomerUnlinkDoc[],
): boolean {
  return originalCustomer !== nextCustomer && (hasLinks || docs.length > 0);
}

/* BR-PRO-9：项目名不得体现客户信息（照 web 同名函数移植）——别名去掉城市前缀与「科技/信息/有限公司」
   通用词后再比（「声谷传媒」写成「声谷」照样是泄露）。2026-10-29 升级为阻断：server PRJ-0036 闸 +
   app/web 表单提交拦截（server 为判算法真值，前端逐字照抄），名字一字未改的存量编辑放行。 */
const CITY = /^(北京|上海|广州|深圳|杭州|成都|西安|南京|武汉|重庆|天津|苏州|无锡|合肥|长沙|郑州|青岛|马鞍山|镇江|毕节)/;
const GENERIC = /(科技|信息|技术|网络|数据|互联|服务|集团|股份|有限公司|公司|（.*?）|\(.*?\))/g;

function custAliases(name: string, short: string): string[] {
  const out = new Set<string>();
  for (const n of [name, short]) {
    if (!n) continue;
    out.add(n);
    const core = n.replace(CITY, "").replace(GENERIC, "").trim();
    if (core.length >= 2) out.add(core);
  }
  return [...out].filter((x) => x.length >= 2);
}

/** 项目名撞客户信息判定单源（BR-PRO-9）：命中返回提示文案，干净返回空串；阻断在调用方落地
 *  （app/web 表单提交拦截 + server PRJ-0036）。客户全档由调用方传入（biz 不 import data）。 */
export function projNameWarn(name: string, custs: { name: string; short: string; code: string }[]): string {
  const n = name.trim();
  if (n === "") return "";
  const hit = custs
    .filter((c) => custAliases(c.name, c.short).some((a) => n.includes(a)))
    .map((c) => ({ label: c.short !== "" ? c.short : c.name, code: c.code }));
  if (hit.length === 0) return "";
  return `项目名里出现了客户信息「${hit.map((c) => c.label).join("、")}」。项目名应改用客户代号（如 ${hit[0]?.code || "K1"}-语音标注一期）。`;
}

/** 提交阻断判据（PRJ-0036 同闸）：命中且项目名相对打开时快照有改动才拦——名字一字未改的存量编辑放行
 *  （存量脏项目改别字段不卡死，server update 同口径）；新建快照传空串即全量复查。 */
export function projNameIssue(
  name: string,
  origName: string,
  custs: { name: string; short: string; code: string }[],
): string {
  const warn = projNameWarn(name, custs);
  return warn !== "" && name.trim() !== origName.trim() ? warn : "";
}

/** 日报缺失项：日期必填；合格率须为数字且 0~100（server PRJ-0035 同判据，空放行，非数字提前提示照
 *  数量「不是数字」先例）；明细行整行空白跳过，选了类型/单位就要数量合法；
 *  allowedCombos = 当前项目计价组合池（三键 type|unit|stage，2026-10-29 升级）——
 *  空池 = 项目没配计价直接点名，池外组合（含历史日报预填的旧值）逐行点名拦。 */
export function dailyMissing(d: {
  date: string;
  quality: string;
  items: { type: string; unit: string; stage?: string; qty: string }[];
  allowedCombos?: { type: string; unit: string; stage: string }[];
}): string[] {
  const missing: string[] = [];
  if (d.date.trim() === "") missing.push("日报日期");
  const q = d.quality.trim();
  if (q !== "" && !Number.isFinite(Number(q))) missing.push("合格率不是数字");
  else if (q !== "" && (Number(q) < 0 || Number(q) > 100)) missing.push("合格率要在 0~100 之间");
  const pool = d.allowedCombos;
  if (pool != null && pool.length === 0) missing.push("项目尚未配置计价，先在网页端「计价配置」里维护");
  const keys = new Set((pool ?? []).map((c) => `${c.type}|${c.unit}|${c.stage ?? ""}`));
  d.items.forEach((item, idx) => {
    const blank = item.type === "" && item.unit === "" && item.qty.trim() === "";
    if (blank) return;
    if (item.type === "" || item.unit === "") missing.push(`第 ${idx + 1} 行明细未选类型/单位`);
    else if (pool != null && pool.length > 0 && !keys.has(`${item.type}|${item.unit}|${item.stage ?? ""}`)) {
      missing.push(`第 ${idx + 1} 行组合不在项目计价里`);
    } else if (item.qty.trim() !== "" && !Number.isFinite(Number(item.qty))) missing.push(`第 ${idx + 1} 行数量不是数字`);
  });
  return missing;
}

/** 结算申请明细草稿行（视图表单行 + 校验入参同形）：金额/方向/手填标记可选，旧调用不传照自动行算 */
export interface SettleDraftLine {
  combo: string;
  qty: string;
  price: string;
  coef: string;
  bonus?: string;
  amount?: string;
  bonusDir?: string;
  amountManual?: boolean;
}

/** 结算明细行校验单源（server validateCreate 与 web ProjSettleInitModal.check 同判据）：
 * 行 = 计价组合草稿（combo 内部键 type|unit|stage）；未选组合 / 池外组合（STL-0025 客户侧镜像）
 * 逐行点名、非数字/负数（STL-0023）/系数越界（STL-0011，整数 0~100）/奖惩金额正数（app 键盘无负号键，
 * 奖/罚方向由表单选择器决定符号）、提交级至少一行数量>0（STL-0024，草稿 submit=false 跳过）与
 * 金额合计必须大于 0；整行空白跳过照 dailyMissing。allowedCombos = 所选供应商在该项目的计价组合池
 * （有 comboId 认组合行 id，缺键回退旧三键，与明细行键、server SettlePricingGate 同口径）；
 * 空池 = 未绑定/未配价直接点名。返回第一条错误文案、空串=通过。 */
export function settleLineIssue(
  lines: SettleDraftLine[],
  submit: boolean,
  allowedCombos?: { comboId?: string; type: string; unit: string; stage: string }[],
): string {
  const pool = allowedCombos;
  if (pool != null && pool.length === 0) return "该供应商在这个项目还没有计价条目，先在网页端「计价配置」里维护";
  const keys = new Set((pool ?? []).map(comboKey));
  let hasPositive = false;
  for (let i = 0; i < lines.length; i++) {
    const l = lines[i]!;
    const blank = l.combo === "" && l.qty.trim() === "" && l.price.trim() === "";
    if (blank) continue;
    if (l.combo === "") return `第 ${i + 1} 行明细未选计价组合`;
    if (pool != null && pool.length > 0 && !keys.has(l.combo)) {
      return `第 ${i + 1} 行组合不在该供应商的项目计价里`;
    }
    const hit = pool?.find((c) => comboKey(c) === l.combo);
    const label = hit ? hit.type || l.combo : l.combo.split("|")[0] || "未选组合";
    const qtyStr = l.qty.trim();
    const qty = qtyStr === "" ? null : parseDec(qtyStr);
    if (qtyStr !== "" && !qty) return `「${label}」的结算数量不是数字`;
    if (qty && qty.int < 0n) return `「${label}」的结算数量不能小于 0`;
    const priceStr = l.price.trim();
    if (priceStr !== "") {
      const price = parseDec(priceStr);
      if (!price) return `「${label}」的执行结算单价不是数字`;
      if (price.int < 0n) return `「${label}」的执行结算单价不能小于 0`;
    }
    const amountStr = (l.amount ?? "").trim();
    if (amountStr !== "") {
      const amount = parseDec(amountStr);
      if (!amount) return `「${label}」的结算金额不是数字`;
      if (amount.int < 0n) return `「${label}」的结算金额不能小于 0`;
    }
    if (l.coef.trim() !== "") {
      const coef = parseDec(l.coef.trim());
      if (!coef || coef.scale > 0 || coef.int < 0n || coef.int > 100n) {
        return `「${label}」的系数要在 0~100 之间`;
      }
    }
    if (l.bonus != null && l.bonus.trim() !== "") {
      const bonus = parseDec(l.bonus.trim());
      if (!bonus) return `「${label}」的奖惩金额不是数字`;
      if (bonus.int < 0n) return `「${label}」的奖惩金额要为正数（罚选「罚」方向）`;
    }
    if (qty && qty.int > 0n) {
      hasPositive = true;
      if (submit && priceStr === "") {
        return `「${label}」有结算数量但未填写执行结算单价，请填写单价后再提交`;
      }
    }
  }
  if (submit && !hasPositive) return "至少有一行结算数量要大于 0";
  if (submit) {
    const total = moneySum(lines.map((l) => {
      const bonusStr = l.bonus?.trim() ?? "";
      const signedBonus = bonusStr === "" ? "0"
        : (l.bonusDir === "-1" && parseDec(bonusStr)?.int !== 0n ? `-${bonusStr}` : bonusStr);
      return settleLine({
        qty: l.qty.trim() === "" ? 0 : l.qty.trim(),
        price: l.price.trim(),
        amount: (l.amount ?? "").trim(),
        amountEdited: l.amountManual === true && (l.amount ?? "").trim() !== "",
        coef: l.coef.trim() === "" ? 100 : l.coef.trim(),
        bonus: signedBonus,
      }).finalAmount;
    }));
    const totalDec = parseDec(total);
    if (totalDec && totalDec.int <= 0n) {
      return "金额合计必须大于 0 —— 扣罚大于结算金额时请线下冲抵或并入下期";
    }
  }
  return "";
}

/** 驳回意见必填（STL-0003 / APR-1050，server 原句；结算 todo 与 settle-detail 两驳回弹层共用）。 */
export function rejectNoteIssue(note: string): string {
  return note.trim() === "" ? "驳回意见为必填" : "";
}

/** 终止原因必填（PRJ-0003 必填口径；文案与 web views/project/index.vue 同句）。 */
export function terminateReasonIssue(reason: string): string {
  return reason.trim() === "" ? "终止原因为必填" : "";
}

/** 状态逆流转原因必填（PRJ-0069 必填口径；文案与 web views/project/index.vue 同句）。 */
export function recycleReasonIssue(reason: string): string {
  return reason.trim() === "" ? "回到执行中必须填原因" : "";
}

/** 催办对象必填（选 PM 发站内信，app 自有口径；web 项目催办是标题/内容弹窗，不同构）。 */
export function urgeTargetIssue(pm: string): string {
  return pm === "" ? "请选择催办对象" : "";
}

/** 日报产量明细至少一行（整行空白不计，与 dailyMissing 的空白行口径同式）；文案在前、
 *  逐行细则走 dailyMissing（组件短路组合，零行为变化）。 */
export function dailyItemsIssue(items: { combo: string; qty: string }[]): string {
  const nonBlank = items.filter((i) => !(i.combo === "" && i.qty.trim() === ""));
  return nonBlank.length === 0 ? "请至少填写一行产量明细" : "";
}

/** 结算申请表单校验单源（settle-apply-form validate 整体收编，顺序逐字保真）：
 *  归属三选（项目/供应商/结算周期）→ 付款月不得早于结算周期（YYYY-MM 字符串序）→
 *  打款公司必填（存草稿同拦, 2026-12-17 刀 2）、至少一行计价明细 → 明细行细则走 settleLineIssue。
 *  文案与 web ProjSettleInitModal.check 的长短句差异在案（见任务计划），本刀零行为变化不改词。 */
export function settleApplyIssue(d: {
  proj: string;
  sup: string;
  month: string;
  payMonth: string;
  requirePayer: boolean;
  payer: string;
  lines: SettleDraftLine[];
  allowedCombos: { comboId?: string; type: string; unit: string; stage: string }[];
  /** 正式提交且无供应商门户账号时阻断（存草稿放行） */
  supNoAcct?: boolean;
}): string {
  if (d.proj === "") return "请选择项目";
  if (d.sup === "") return "请选择供应商";
  if (d.month === "") return "请选择结算周期";
  if (d.payMonth !== "" && d.payMonth < d.month) return "付款月不能早于结算周期";
  if (d.payer === "") return "请选择打款公司";
  const filled = d.lines.filter((l) => !(l.combo === "" && l.qty.trim() === "" && l.price.trim() === ""));
  if (filled.length === 0) return "请至少填写一行计价明细";
  const lineIssue = settleLineIssue(d.lines, d.requirePayer, d.allowedCombos);
  if (lineIssue !== "") return lineIssue;
  if (d.requirePayer && d.supNoAcct) {
    return "这家供应商还没有系统账号（门户账号） —— 结算确认、上传盖章件与发票都要他本人操作";
  }
  return "";
}

/** 工作汇报缺失项 (V203, 与 server REPORT-1001/1003 同口径; 文案与 web data/report.ts 逐字同步)：
 *  今日工作必填、汇报对象至少一人。 */
export function workReportMissing(d: { today: string; receiverCount: number }): string[] {
  const out: string[] = [];
  if (d.today.trim() === "") out.push("今日工作");
  if (d.receiverCount === 0) out.push("汇报对象");
  return out;
}

/** 缺失项聚合成一句 toast 文案；空数组给空串（通过）。 */
export function aggregateMissing(missing: string[]): string {
  return missing.length > 0 ? `请填写：${missing.join("、")}` : "";
}

/* ── 修改密码（与 web 登录页改密卡 / server AuthService 逐字同文案口径）── */

/** 规则提示（web login 页逐字）。 */
export const PASSWORD_RULE_TEXT = "密码规则：至少 8 位，且同时包含字母与数字。";

/** 弱密码报错（server SysAuthErrorCode SYS-0005 逐字，半角逗号原样；前端先挡一道，服务端仍是闸）。 */
export const PASSWORD_WEAK_MSG = "密码至少 8 位, 且须同时包含字母和数字";

/** 两次新密码不一致（web login 页逐字）。 */
export const PASSWORD_MISMATCH_MSG = "两次输入的新密码不一致";

/* server SystemConstants.RE_PASSWORD 同式：至少 8 位且同时含字母 + 数字（新旧相同前后端均不拦）。 */
const RE_PASSWORD = /^(?=.*[A-Za-z])(?=.*\d).{8,}$/;

/** 改密三框客户端预检：返回第一条错误文案，空串=通过（必填→弱密码→两次一致，顺序与报错优先级固定）。 */
export function passwordIssues(d: { oldPassword: string; newPassword: string; confirm: string }): string {
  if (d.oldPassword === "") return "请输入原密码";
  if (d.newPassword === "") return "请输入新密码";
  if (!RE_PASSWORD.test(d.newPassword)) return PASSWORD_WEAK_MSG;
  if (d.newPassword !== d.confirm) return PASSWORD_MISMATCH_MSG;
  return "";
}

/** 任务日报量校验（V238 今日填报；server BASE-1014 同判据：非负、≤ DAILY_QTY_MAX；
 *  空输入放行 = 报 0 停报，逐任务点名由调用方拼任务名）。 */
export const BASE_DAILY_QTY_MAX = 1000000;

export function baseDailyQtyIssue(title: string, input: string): string {
  const v = input.trim();
  if (v === "") return "";
  if (!Number.isFinite(Number(v))) return `「${title}」的当日量不是数字`;
  if (Number(v) < 0) return `「${title}」的当日量不能小于 0`;
  if (Number(v) > BASE_DAILY_QTY_MAX) return `「${title}」的当日量不能超过 ${BASE_DAILY_QTY_MAX}`;
  return "";
}

/** 补卡表单预检（红线 C2 单源）：返回第一条错误文案，空串=通过（卡型 → 时刻 HH:mm）。 */
export function patchCardIssue(punchType: string, hhmm: string): string {
  if (punchType !== "1" && punchType !== "2") return "请选择补哪一卡";
  if (!/^\d{2}:\d{2}$/.test(hhmm.trim())) return "补卡时刻格式为 HH:mm";
  return "";
}
