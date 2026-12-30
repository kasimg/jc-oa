// 新迁移破坏性 DDL 静态闸 (server.full.migration-ddl):
// 扫描 base..HEAD 新增的 Flyway 迁移 SQL (V*.sql), 拦截高危破坏性 DDL/DML:
//   1. DROP TABLE / DROP COLUMN
//   2. TRUNCATE [TABLE]
//   3. ALTER TABLE ... ADD [COLUMN] ... NOT NULL 且无 DEFAULT
//   4. 无 WHERE 的 UPDATE / DELETE FROM
// 确需执行须在命中行或前一行写显式注解: -- ddl-ok: <非空理由>
import fs from "node:fs";
import path from "node:path";
import {
  ROOT,
  fail,
  fixtureText,
  gitOutput,
  parseCheckArgs,
  pass,
} from "../lib/core.mjs";
import { changedFiles, resolveChangeBase } from "../lib/change-base.mjs";

const RULE = "server.full.migration-ddl";
const MIGRATION_PREFIX = "server/src/main/resources/db/migration/";
const VERSION_SQL = /^V\d+__.+\.sql$/;
const DDL_OK = /--\s*ddl-ok\s*:\s*(\S.+)$/;

const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/migration-ddl.mjs | --fixture <sql 文件>");
  process.exit(0);
}

/** 剥除 /* ... *\/ 块注释与 -- 行注释（保留换行，保持行号一致） */
function stripComments(sql) {
  let out = "";
  let inSingle = false;
  let inBlock = false;
  let inLine = false;
  for (let i = 0; i < sql.length; i += 1) {
    const ch = sql[i];
    const next = sql[i + 1] ?? "";
    if (inLine) {
      if (ch === "\n") {
        inLine = false;
        out += "\n";
      } else {
        out += " ";
      }
      continue;
    }
    if (inBlock) {
      if (ch === "*" && next === "/") {
        inBlock = false;
        out += "  ";
        i += 1;
      } else {
        out += ch === "\n" ? "\n" : " ";
      }
      continue;
    }
    if (inSingle) {
      out += ch;
      if (ch === "'" && next === "'") {
        out += next;
        i += 1;
      } else if (ch === "'") {
        inSingle = false;
      }
      continue;
    }
    if (ch === "-" && next === "-") {
      inLine = true;
      out += "  ";
      i += 1;
      continue;
    }
    if (ch === "/" && next === "*") {
      inBlock = true;
      out += "  ";
      i += 1;
      continue;
    }
    if (ch === "'") {
      inSingle = true;
      out += ch;
      continue;
    }
    out += ch;
  }
  return out;
}

/** 按分号拆分 SQL 语句（忽略单引号字符串内的分号），返回 { text, startLine, endLine } */
function splitStatements(rawSql, cleanSql) {
  const stmts = [];
  let start = 0;
  let inSingle = false;
  let line = 1;
  let stmtStartLine = 1;
  let hasContent = false;
  for (let i = 0; i < cleanSql.length; i += 1) {
    const ch = cleanSql[i];
    const next = cleanSql[i + 1] ?? "";
    if (!hasContent && !/\s/.test(ch)) {
      hasContent = true;
      stmtStartLine = line;
    }
    if (inSingle) {
      if (ch === "'" && next === "'") {
        i += 1;
      } else if (ch === "'") {
        inSingle = false;
      }
    } else if (ch === "'") {
      inSingle = true;
    } else if (ch === ";") {
      const piece = cleanSql.slice(start, i).trim();
      if (piece) {
        stmts.push({ text: piece, startLine: stmtStartLine, endLine: line });
      }
      start = i + 1;
      hasContent = false;
    }
    if (ch === "\n") {
      line += 1;
    }
  }
  const tail = cleanSql.slice(start).trim();
  if (tail) {
    stmts.push({ text: tail, startLine: stmtStartLine, endLine: line });
  }
  return stmts;
}

function hasDdlOk(rawLines, startLine, endLine) {
  const from = Math.max(1, startLine - 1);
  const to = Math.min(rawLines.length, endLine);
  for (let ln = from; ln <= to; ln += 1) {
    if (DDL_OK.test(rawLines[ln - 1] ?? "")) {
      return true;
    }
  }
  return false;
}

export function scanSql(fileLabel, rawSql) {
  const rawLines = rawSql.split("\n");
  const cleanSql = stripComments(rawSql);
  const stmts = splitStatements(rawSql, cleanSql);
  const hits = [];

  for (const stmt of stmts) {
    if (hasDdlOk(rawLines, stmt.startLine, stmt.endLine)) {
      continue;
    }
    const norm = stmt.text.replace(/\s+/g, " ").trim();
    const loc = `${fileLabel}:${stmt.startLine}`;

    if (/\bDROP\s+TABLE\b/i.test(norm)) {
      hits.push(`${loc} 禁止 DROP TABLE（数据不可逆丢失；确需执行加 -- ddl-ok: <理由>）`);
      continue;
    }
    if (/\bALTER\s+TABLE\b[\s\S]*\bDROP\s+(?:COLUMN\s+)?(?!CONSTRAINT\b|INDEX\b|DEFAULT\b|EXPRESSION\b|IDENTITY\b|NOT\b|IF\b)/i.test(norm)) {
      hits.push(`${loc} 禁止 ALTER TABLE DROP COLUMN（旧版运行中代码会炸且丢列数据；确需执行加 -- ddl-ok: <理由>）`);
      continue;
    }
    if (/\bTRUNCATE\s+(?:TABLE\s+)?\S+/i.test(norm)) {
      hits.push(`${loc} 禁止 TRUNCATE（全表清空；确需执行加 -- ddl-ok: <理由>）`);
      continue;
    }
    if (/\bALTER\s+TABLE\b[\s\S]*\bADD\s+(?:COLUMN\s+)?(?!CONSTRAINT\b)[^,;]+\bNOT\s+NULL\b/i.test(norm)) {
      // 检查每个 ADD [COLUMN] 子句：带 NOT NULL 必须同时带 DEFAULT
      const clauses = norm.split(",");
      for (const clause of clauses) {
        if (/\bADD\s+(?:COLUMN\s+)?(?!CONSTRAINT\b)/i.test(clause) && /\bNOT\s+NULL\b/i.test(clause) && !/\bDEFAULT\b/i.test(clause)) {
          hits.push(`${loc} 禁止无 DEFAULT 的 ADD COLUMN ... NOT NULL（生产已有行迁移必失败；补 DEFAULT 或加 -- ddl-ok: <理由>）`);
          break;
        }
      }
      continue;
    }
    if (/^DELETE\s+FROM\b/i.test(norm) && !/\bWHERE\b/i.test(norm)) {
      hits.push(`${loc} 禁止无 WHERE 的 DELETE FROM（全表误删风险；补 WHERE 或加 -- ddl-ok: <理由>）`);
      continue;
    }
    if (/^UPDATE\s+\S+\s+SET\b/i.test(norm) && !/\bWHERE\b/i.test(norm)) {
      hits.push(`${loc} 禁止无 WHERE 的全表 UPDATE（误改全表风险；补 WHERE 或加 -- ddl-ok: <理由>）`);
    }
  }
  return hits;
}

const fixture = fixtureText(args);
if (fixture !== null) {
  const hits = scanSql(args.fixture, fixture);
  if (hits.length > 0) {
    fail(`${RULE}: fixture 违例:\n  ${hits.join("\n  ")}`, 2);
  }
  pass(`${RULE}: fixture 无破坏性 DDL`);
  process.exit(0);
}

const baseRef = process.env.HARNESS_BASE || "origin/main";
const resolved = resolveChangeBase(baseRef);
if (!resolved.ok) {
  fail(`${RULE}: 无法解析比较基线 ${baseRef}（${resolved.error}）`, 2);
}
const diff = changedFiles(resolved.commit);
if (!diff.ok) {
  fail(`${RULE}: ${diff.error}`, 2);
}

const sqlFiles = diff.files.filter((file) => {
  if (!file.startsWith(MIGRATION_PREFIX)) {
    return false;
  }
  const name = file.slice(MIGRATION_PREFIX.length);
  return VERSION_SQL.test(name) && fs.existsSync(path.join(ROOT, file));
});

if (sqlFiles.length === 0) {
  pass(`${RULE}: 相对基线无新增/改动迁移 SQL，跳过`);
  process.exit(0);
}

const hits = [];
for (const file of sqlFiles) {
  const raw = fs.readFileSync(path.join(ROOT, file), "utf8");
  hits.push(...scanSql(file, raw));
}

if (hits.length > 0) {
  for (const hit of hits) {
    console.error(`  ${hit}`);
  }
  fail(`${RULE}: 发现 ${hits.length} 处高危破坏性 DDL/DML（确需执行请加 -- ddl-ok: <理由>）`, 2);
}

pass(`${RULE}: 检查 ${sqlFiles.length} 个迁移文件，无破坏性 DDL/DML`);
