/**
 * 供应商门户黑盒逐页走查 (拷问 Q22 遗留收口, 2026-10-14) —— portal 是独立 Vite app (5175),
 * 主站走查器 (tests/walk.mjs) 已按裁决排除门户行; 本器照同款判据 (正文渲染够长 + 无 JS 异常 +
 * 无 4xx/5xx) 走 portal 自己的地图行 (来源与主站同一份 gen-map)。
 *
 *   node tests/walk-portal.mjs              # 打缺省 5175, 注入门户会话过路由闸口
 *   BASE=http://localhost:5199 node tests/walk-portal.mjs   # 打别的实例
 *   SHOTS=0 ...                             # 只判不截图
 *
 * 会话注入: portal/src/session.ts 的 {user,name,sid}; sid=S001 (财务演示档案, 门户
 * settle/projects 取数都认它)。login/invite 是公开页, 先于会话注入走 (路由守卫会把
 * 已登录的 /login 弹回 /portal, 顺序反了登录页就永远走不到)。
 * invite 用假 token, 判「渲染出文案」不判邀请链 (邀请链归 tests/ 里的单测)。
 *
 * 环境变量: BASE / SHOTS / MIN_TEXT(正文阈值, 默认 200) / NAV_TIMEOUT / TAG
 */
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { build as buildMap } from '../tools/gen-map.mjs'
import { Walk, openBrowser } from './helpers/cdp.mjs'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const env = process.env

/** 地图行 → 门户走查计划 (纯函数): 公开页(无会话) / 登录页实页 / 详情(从列表页取实参) */
export function buildPortalPlan(rows) {
  const portal = rows.filter((r) => r.group === '供应商门户')
  const publics = portal.filter((r) => r.path === '/login' || r.path.startsWith('/invite'))
  const authed = portal.filter((r) => !r.path.includes(':') && r.path !== '/login' && !r.path.startsWith('/invite'))
  const detail = portal.find((r) => r.path.includes(':') && !r.path.startsWith('/invite')) || null
  return { publics, authed, detail }
}

/** 详情路由实参: /portal/projects 列表页里第一条详情链接 (不猜 id, 与主站器同款纪律) */
async function firstDetailHref(walk, base, detail) {
  const from = detail.path.slice(0, detail.path.lastIndexOf('/:'))
  try {
    await walk.goto(`${base}${from}`)
    await walk.ready({ timeout: +(env.NAV_TIMEOUT || 30000), minText: +(env.MIN_TEXT || 200), label: from })
    const hrefs = await walk.evalJs(
      `[...document.querySelectorAll('a[href]')].map(a=>a.getAttribute('href'))` +
      `.filter(h=>h&&h.startsWith('${from}/'))`,
    )
    return (hrefs || [])[0] || null
  } catch {
    return null
  }
}

async function main() {
  const base = env.BASE || 'http://localhost:5175'
  const navTimeout = +(env.NAV_TIMEOUT || 30000)
  const minText = +(env.MIN_TEXT || 200)
  const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
  const tag = env.TAG ? `${env.TAG}_` : ''
  const shotDir = join(ROOT, 'docs', 'shots', 'walk')
  const wantShots = env.SHOTS !== '0'

  const { rows } = buildMap()
  const plan = buildPortalPlan(rows)

  let fail = 0
  const bad = []
  const ok = (name, cond, extra = '') => {
    if (cond) console.log(`  ✓ ${name}`)
    else { fail++; bad.push(name); console.log(`  ✗ ${name}${extra ? ' — ' + extra : ''}`) }
  }
  const shot = async (name) => {
    if (!wantShots) return
    await walk.shot(join(shotDir, `${ts}${tag}_${name.replace(/[ /]/g, '-')}.png`))
  }

  console.log(`\n— 供应商门户黑盒走查: ${base} (${plan.publics.length} 公开 + ${plan.authed.length} 实页 + ${plan.detail ? 1 : 0} 详情) —`)
  const browser = await openBrowser()
  const walk = await new Walk(browser).open()

  // 公开页先走 (会话还没注入): 登录页 + 入驻邀请(假 token, 只判不白屏)
  for (const p of plan.publics) {
    try {
      await walk.goto(`${base}${p.path}`)
      await walk.ready({ timeout: navTimeout, minText: Math.min(minText, 80), label: p.path })
      ok(`${p.title} ${p.path}`, true)
      await shot(p.title)
    } catch (e) {
      ok(`${p.title} ${p.path}`, false, String(e.message).slice(0, 120))
      await shot(`${p.title}-失败`)
    }
  }

  // 注入门户会话过路由闸口 (键与形状照 portal/src/session.ts)
  await walk.initScript(
    `localStorage.setItem('oa-copy.portal-session', JSON.stringify(` +
    `{user:'s0001',name:'张云',sid:'S001'}))`,
  )

  // 详情实参从列表页拿 (已带会话)
  let detailPath = null
  if (plan.detail) detailPath = await firstDetailHref(walk, base, plan.detail)

  for (const p of plan.authed) {
    const label = `${p.title} ${p.path}`
    try {
      await walk.goto(`${base}${p.path}`)
      await walk.ready({ timeout: navTimeout, minText, label })
      ok(label, true)
      await shot(p.title)
    } catch (e) {
      ok(label, false, String(e.message).slice(0, 120))
      await shot(`${p.title}-失败`)
    }
  }

  if (plan.detail) {
    const label = `${plan.detail.title} ${detailPath ?? '(列表页没有可点的详情链接)'}`.trim()
    if (!detailPath) {
      console.log(`  · ${plan.detail.title}: 列表页没有可点的详情链接, 跳过（不判红）`)
    } else {
      try {
        await walk.goto(`${base}${detailPath}`)
        await walk.ready({ timeout: navTimeout, minText, label: detailPath })
        ok(label, true)
        await shot(plan.detail.title)
      } catch (e) {
        ok(label, false, String(e.message).slice(0, 120))
        await shot(`${plan.detail.title}-失败`)
      }
    }
  }

  // 登录前的 /api 401 是正常噪音 (主站器同款过滤)
  walk.apiLog.length = 0
  const errs = walk.realErrors()
  ok('全程无浏览器 JS 错误', errs.length === 0, errs.slice(0, 3).join(' | '))
  const net = walk.apiBad.filter((x) => !/401|登录已过期/.test(x))
  ok('全程无 4xx/5xx 接口', net.length === 0, net.slice(0, 3).join(' | '))

  console.log(
    fail
      ? `\n结果：${fail} 项未通过\n  ${bad.join('\n  ')}\n${wantShots ? `证据截图：${shotDir}\n` : ''}`
      : `\n结果：门户走查全部通过${wantShots ? `（截图 ${shotDir}/${ts}${tag}*）` : ''}\n`,
  )
  await browser.close()
  process.exit(fail ? 1 : 0)
}

/* 被测试 import 时只导纯函数, 不驱动浏览器 */
if (process.argv[1] && process.argv[1].endsWith('walk-portal.mjs')) {
  main().catch((e) => {
    console.error(`门户走查未跑完: ${e.message}`)
    process.exit(2)
  })
}
