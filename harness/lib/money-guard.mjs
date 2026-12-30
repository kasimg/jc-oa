// 金额精度静态防回潮规则 (ADR 0005): 服务端禁裸 BigDecimal.setScale 与 Double 金额/单价输出;
// 前端 (Web/门户/App) 禁裸 .toFixed() 与 Math.round(... * 100) / 100; 公共金额模块与人事薪资/社保豁免。

const SERVER_DOMAIN_PREFIXES = [
  "server/src/main/java/com/jc/oa/settle/",
  "server/src/main/java/com/jc/oa/reconcile/",
  "server/src/main/java/com/jc/oa/ar/",
  "server/src/main/java/com/jc/oa/expense/",
  "server/src/main/java/com/jc/oa/reim/",
  "server/src/main/java/com/jc/oa/fin/",
  "server/src/main/java/com/jc/oa/accounting/",
  "server/src/main/java/com/jc/oa/project/",
  "server/src/main/java/com/jc/oa/customer/",
  "server/src/main/java/com/jc/oa/pricinghistory/",
  "server/src/main/java/com/jc/oa/supplier/",
];

const SERVER_EXEMPT_PREFIXES = [
  "server/src/main/java/com/jc/oa/common/base/OaMoneyUtils.java",
  "server/src/main/java/com/jc/oa/hros/payroll/",
  "server/src/main/java/com/jc/oa/hros/social/",
];

const WEB_BIZ_RE =
  /^web\/src\/biz\/(settle|pricing|projPricingDraft|projectForecast|reconcile|operating|contracts|reim|receivables|arOcr|bank|board|customers|supplier|proj|bizTimeline|money|decimal)[^/]*\.ts$/;
const WEB_DATA_RE =
  /^web\/src\/data\/(settle|invoice|receivable|recon|operating|cost|exptree|fin|expense|econtract|reimburse|contract|project|pricing|bank|acct|coacct|board|reportSettle|supplier)[^/]*\.ts$/;
const WEB_COMPONENT_RE =
  /^web\/src\/components\/(?:(?:Settle|Ar|Ap|Bank|Contract|Customer|Fin|Invoice|Operating|Proj|Reim|Supplier|Pricing|SysPricing|Recon|Reconcile|Cost|Expense|Bill|BaseSettleRecon|ReportSettle)(?=[A-Z])|use(?:Settle|Ar|Ap|Bank|Contract|Customer|Fin|Invoice|Operating|Proj|Reim|Supplier|Pricing))[^/]*\.(?:vue|ts)$/;
const WEB_VIEW_RE =
  /^web\/src\/views\/(settle|reconcile|reconcileexceptions|operating|ar|invoices|ap|contracts|customer|customers|project|projects|pricinghistory|reim|cost|exptree|coacct|acctsubject|finboard|boardfin|bank|supplier|suppliers|board|econtract)(?:\/|$)/;

const APP_BIZ_RE = /^app\/src\/biz\/(settle|pricing|format|assets|baseDaily|money|decimal)\.ts$/;
const APP_DATA_RE = /^app\/src\/data\/(settle|projects|customers|suppliers)\.ts$/;
const APP_PAGE_RE = /^app\/src\/pages\/(?:settle|bill|project|customer|base-daily)[^/]*(?:\/|$)/;
const APP_COMPONENT_RE = /^app\/src\/components\/(?:AmountText|Money)[^/]*\.vue$/;

const MONEY_EXEMPT_RES = [
  /^server\/src\/main\/java\/com\/jc\/oa\/common\/base\/OaMoneyUtils\.java$/,
  /^web\/src\/biz\/money\.ts$/,
  /^web\/src\/biz\/decimal\.ts$/,
  /^app\/src\/biz\/money\.ts$/,
  /^app\/src\/biz\/decimal\.ts$/,
  /^web\/src\/utils\/format\.ts$/,
  /^web\/src\/(?:data\/(?:payroll[^/]*|selfPayroll|social)\.ts|views\/(?:payroll|social)\/|components\/(?:Payroll|Social)[^/]*\.vue$|utils\/payroll[^/]*\.ts$)/,
  /^app\/src\/(?:biz\/payslip\.ts|pages\/payslips\/)/,
];

export function isMoneyExempt(relPath) {
  return SERVER_EXEMPT_PREFIXES.some((prefix) => relPath === prefix || relPath.startsWith(prefix))
    || MONEY_EXEMPT_RES.some((pattern) => pattern.test(relPath));
}

export function isMoneyDomain(scope, relPath) {
  if (scope === "server") {
    return SERVER_DOMAIN_PREFIXES.some((prefix) => relPath.startsWith(prefix));
  }
  if (scope === "web") {
    return relPath.startsWith("web/portal/src/")
      || WEB_BIZ_RE.test(relPath) || WEB_DATA_RE.test(relPath)
      || WEB_COMPONENT_RE.test(relPath) || WEB_VIEW_RE.test(relPath);
  }
  if (scope === "app") {
    return APP_BIZ_RE.test(relPath) || APP_DATA_RE.test(relPath)
      || APP_PAGE_RE.test(relPath) || APP_COMPONENT_RE.test(relPath);
  }
  return false;
}

export function inferScopeFromPath(relPath) {
  // Windows 绝对路径分隔符是 \（meta-check 传 path.join 结果），统一成 / 再判作用域
  const normalized = relPath.replace(/\\/g, "/");
  const match = /(?:^|\/)(server|web|app)\./.exec(normalized) ?? /\/(server|web|app)\//.exec(normalized);
  return match ? match[1] : null;
}

const REGEX_PRECEDING_KEYWORDS = new Set([
  "return", "typeof", "instanceof", "in", "of", "case", "delete", "void",
  "throw", "new", "else", "do", "yield", "await",
]);

/** 剥注释并清空字符串/正则字面量内容, 保行号; JS 模板字符串仍扫 ${} 插值表达式 */
export function stripComments(source, { js = true, vue = false } = {}) {
  const chars = source.split("");
  const n = chars.length;
  const blank = (idx) => {
    if (idx >= 0 && idx < n && chars[idx] !== "\n") chars[idx] = " ";
  };
  let i = 0;

  function skipQuoted(quote) {
    i += 1;
    while (i < n) {
      const c = chars[i];
      if (c === "\\") {
        blank(i);
        blank(i + 1);
        i += 2;
      } else if (c === quote) {
        i += 1;
        return;
      } else if (c === "\n") {
        i += 1;
        return;
      } else {
        blank(i);
        i += 1;
      }
    }
  }

  function skipTextBlock() {
    i += 3;
    while (i < n) {
      if (chars[i] === "\\") {
        blank(i);
        blank(i + 1);
        i += 2;
      } else if (source.startsWith('"""', i)) {
        i += 3;
        return;
      } else {
        blank(i);
        i += 1;
      }
    }
  }

  function regexAllowed() {
    let j = i - 1;
    while (j >= 0 && /\s/.test(chars[j])) j -= 1;
    if (j < 0) return true;
    const prev = chars[j];
    if (/[A-Za-z0-9_$)\]'"`]/.test(prev)) {
      if (!/[A-Za-z_$]/.test(prev)) return false;
      let k = j;
      while (k >= 0 && /[A-Za-z0-9_$]/.test(chars[k])) k -= 1;
      return REGEX_PRECEDING_KEYWORDS.has(chars.slice(k + 1, j + 1).join(""));
    }
    return true;
  }

  function skipRegex() {
    let j = i + 1;
    let inClass = false;
    while (j < n) {
      const c = chars[j];
      if (c === "\n") return false;
      if (c === "\\") {
        j += 2;
        continue;
      }
      if (c === "[") inClass = true;
      else if (c === "]") inClass = false;
      else if (c === "/" && !inClass) {
        for (let k = i; k <= j; k += 1) blank(k);
        j += 1;
        while (j < n && /[A-Za-z]/.test(chars[j])) {
          blank(j);
          j += 1;
        }
        i = j;
        return true;
      }
      j += 1;
    }
    return false;
  }

  function skipTemplate() {
    i += 1;
    while (i < n) {
      const c = chars[i];
      if (c === "\\") {
        blank(i);
        blank(i + 1);
        i += 2;
      } else if (c === "`") {
        i += 1;
        return;
      } else if (c === "$" && chars[i + 1] === "{") {
        i += 2;
        processCode(true, n);
        if (i < n && chars[i] === "}") i += 1;
      } else {
        blank(i);
        i += 1;
      }
    }
  }

  function processCode(stopAtTemplateBrace, endAt) {
    let braceDepth = 0;
    while (i < n && i < endAt) {
      const c = chars[i];
      const next = chars[i + 1];
      if (c === "/" && next === "/") {
        blank(i);
        blank(i + 1);
        i += 2;
        while (i < n && i < endAt && chars[i] !== "\n") {
          blank(i);
          i += 1;
        }
      } else if (c === "/" && next === "*") {
        blank(i);
        blank(i + 1);
        i += 2;
        while (i < n && i < endAt && !(chars[i] === "*" && chars[i + 1] === "/")) {
          blank(i);
          i += 1;
        }
        if (i < n && i < endAt) {
          blank(i);
          blank(i + 1);
          i += 2;
        }
      } else if (c === "<" && source.startsWith("<!--", i)) {
        for (let k = 0; k < 4; k += 1) blank(i + k);
        i += 4;
        while (i < n && i < endAt && !source.startsWith("-->", i)) {
          blank(i);
          i += 1;
        }
        if (i < n && i < endAt) {
          for (let k = 0; k < 3; k += 1) blank(i + k);
          i += 3;
        }
      } else if (c === '"' || c === "'") {
        if (!js && c === '"' && source.startsWith('"""', i)) skipTextBlock();
        else skipQuoted(c);
      } else if (js && c === "`") {
        skipTemplate();
      } else if (js && c === "/" && regexAllowed() && skipRegex()) {
        // 正则字面量整段清空
      } else if (c === "{") {
        braceDepth += 1;
        i += 1;
      } else if (c === "}") {
        if (stopAtTemplateBrace && braceDepth === 0) return;
        braceDepth -= 1;
        i += 1;
      } else {
        i += 1;
      }
    }
  }

  function processHtml() {
    while (i < n) {
      if (source.startsWith("<!--", i)) {
        for (let k = 0; k < 4; k += 1) blank(i + k);
        i += 4;
        while (i < n && !source.startsWith("-->", i)) {
          blank(i);
          i += 1;
        }
        if (i < n) {
          for (let k = 0; k < 3; k += 1) blank(i + k);
          i += 3;
        }
      } else if (/^<script(?![A-Za-z0-9])/i.test(source.slice(i, i + 8))) {
        while (i < n && source[i] !== ">") i += 1;
        if (i < n) i += 1;
        const close = source.toLowerCase().indexOf("</script", i);
        processCode(false, close === -1 ? n : close);
        if (close === -1) return;
        while (i < n && source[i] !== ">") i += 1;
        if (i < n) i += 1;
      } else {
        i += 1;
      }
    }
  }

  if (vue) processHtml();
  else processCode(false, n);
  return chars.join("");
}

function lineOf(source, index) {
  return source.slice(0, index).split("\n").length;
}

function scanServer(cleaned) {
  const lines = cleaned.split("\n");
  const hits = [];
  for (const match of cleaned.matchAll(/\.\s*setScale\s*\(/g)) {
    hits.push({ line: lineOf(cleaned, match.index), message: "直调 BigDecimal.setScale (改用 OaMoneyUtils)" });
  }
  for (const match of cleaned.matchAll(/\.\s*doubleValue\s*\(/g)) {
    hits.push({
      line: lineOf(cleaned, match.index),
      message: "金额/单价直转 doubleValue (改用 OaMoneyUtils 十进制字符串/单点边界)",
    });
  }
  for (const match of cleaned.matchAll(/\b(?:Double|double)\b/g)) {
    const line = lineOf(cleaned, match.index);
    const text = (lines[line - 1] ?? "").trim();
    if (text.startsWith("import ") || text.startsWith("package ")) continue;
    hits.push({ line, message: "金额/单价输出禁经 Double/double (改用 OaMoneyUtils)" });
  }
  return hits;
}

function scanFrontend(cleaned) {
  const hits = [];
  for (const match of cleaned.matchAll(/\.\s*toFixed\s*\(/g)) {
    hits.push({ line: lineOf(cleaned, match.index), message: "裸 .toFixed() (改用公共金额模块)" });
  }
  for (const match of cleaned.matchAll(/Math\.round\s*\(/g)) {
    const start = match.index + match[0].length;
    let depth = 1;
    let i = start;
    for (; i < cleaned.length && depth > 0; i += 1) {
      if (cleaned[i] === "(") depth += 1;
      else if (cleaned[i] === ")") depth -= 1;
    }
    if (depth !== 0) continue;
    const close = i - 1;
    const arg = cleaned.slice(start, close);
    if (!/\*\s*100\b/.test(arg)) continue;
    if (!/^\s*\/\s*100\b/.test(cleaned.slice(close + 1))) continue;
    hits.push({
      line: lineOf(cleaned, match.index),
      message: "Math.round(... * 100) / 100 裸浮点舍入 (改用公共金额模块)",
    });
  }
  return hits;
}

export function scanSource(scope, relPath, source, { assumeDomain = false } = {}) {
  if (!assumeDomain && (isMoneyExempt(relPath) || !isMoneyDomain(scope, relPath))) {
    return [];
  }
  const vue = relPath.endsWith(".vue");
  const cleaned = vue
    ? stripComments(source, { js: true, vue: true })
    : stripComments(source, { js: scope !== "server" });
  const hits = scope === "server" ? scanServer(cleaned) : scanFrontend(cleaned);
  return hits.map((hit) => `${relPath}:${hit.line}: ${hit.message}`);
}
