/**
 * 黑盒逐页走查 —— 仿 SRC/tests/blackbox-browser.mjs，页面清单不手写而由 OPT-03 的地图生成源给出。
 *
 *   node tests/walk.mjs                                     # 打缺省 5174, 注入会话过路由闸口
 *   BASE=http://localhost:5198 node tests/walk.mjs           # 打 mock 轨临时 server
 *   LOGIN=1 W_PASS='oa@2026' node tests/walk.mjs             # 真走登录表单
 *   ONLY=/settle,/ar node tests/walk.mjs                     # 只走改动涉及的页（改一页跑一页）
 *   SHOTS=0 node tests/walk.mjs                              # 只判不截图
 *   门户走查另起: node tests/walk-portal.mjs (5175, Q22 收口)
 *
 * 判据两问: 正文渲染够长（不白屏）+ 全程无 JS 异常。写动作一律不点 —— 那是各域 tests/*.test.ts
 * 与域内冒烟的活, 只读走查才能反复跑、跑完不留脏数据。
 * 结果: 全过退 0, 任一项不过退 1 并列出失败页, 可直接接进同步线/优化线的验收步骤。
 *
 * 环境变量: BASE / LOGIN / ONLY / SHOTS / W_USER / W_PASS / SESSION_NAME / SESSION_ROLE
 *          NAV_TIMEOUT(毫秒, 默认 30000) / MIN_TEXT(正文阈值, 默认 200) / TAG(截图文件名前缀)
 *          (账号键刻意不叫 USER/PASS: USER 是 shell 自带的登录用户名, 拿它当账号会静默登错)
 */
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { build as buildMap } from '../tools/gen-map.mjs'
import { Walk, openBrowser } from './helpers/cdp.mjs'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const env = process.env

/**
 * 地图行 → 走查计划（纯函数, 由 tests/walk-plan.test.ts 钉住）。
 * 占位页不进计划（点了就是「开发中」, 判它白屏没意义）; 详情路由带 :参数, 单列一段等列表页给真 id。
 * 供应商门户行不进本计划: portal 是独立 Vite app (5175), 本走查器打主站 BASE (5174),
 * 混进来只会整片误报白屏 —— 门户走查另起 (Q22, 2026-10-14), 不在本器硬凑。
 */
export function buildPlan(rows) {
  const main = rows.filter((r) => r.group !== '供应商门户')
  const pages = main.filter((r) => !r.placeholder && !r.detail).map((r) => ({ title: r.title, path: r.path }))
  const details = main
    .filter((r) => r.detail)
    .map((r) => ({
      title: r.title,
      prefix: r.path.slice(0, r.path.lastIndexOf('/:') + 1),
      from: `/${r.name}s`,
    }))
  return { pages, details }
}

/** 列表页里第一条详情链接 → 详情路由的实参 (不猜 id: mock 轨与 API 轨的 id 本来就不是同一批) */
async function firstDetailHrefs(walk, base, details) {
  const out = {}
  for (const d of details) {
    if (d.from in out) continue
    try {
      await walk.goto(`${base}${d.from}`)
      await walk.ready({ timeout: +(env.NAV_TIMEOUT || 30000), minText: +(env.MIN_TEXT || 200), label: d.from })
      const hrefs = await walk.evalJs(
        `[...document.querySelectorAll('a[href]')].map(a=>a.getAttribute('href')).filter(h=>h&&h.startsWith(${JSON.stringify(d.prefix)}))`,
      )
      out[d.from] = (hrefs || [])[0] || null
    } catch {
      out[d.from] = null
    }
  }
  return out
}

/* 侧边栏里有这条链接就走真导航（顺带验菜单链接没断）, 没有则直接 goto */
async function gotoPage(walk, base, path) {
  const clicked = await walk
    .evalJs(`(()=>{const a=document.querySelector('a[href="${path}"]'); if(a){a.click(); return true} return false})()`)
    .catch(() => false)
  if (!clicked) await walk.goto(`${base}${path}`)
}

async function main() {
  const base = env.BASE || 'http://localhost:5174'
  const navTimeout = +(env.NAV_TIMEOUT || 30000)
  const minText = +(env.MIN_TEXT || 200)
  const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
  const tag = env.TAG ? `${env.TAG}_` : ''
  const shotDir = join(ROOT, 'docs', 'shots', 'walk')
  const wantShots = env.SHOTS !== '0'

  const { rows } = buildMap()
  const plan = buildPlan(rows)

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

  console.log(`\n— 黑盒逐页走查: ${base} (${plan.pages.length} 实页 + ${plan.details.length} 详情) —`)
  const browser = await openBrowser()
  const walk = await new Walk(browser).open()

  if (env.LOGIN) {
    await walk.goto(`${base}/login`)
    // 等登录框真的出现, 不等固定时长 (SRC: 光等 domcontentloaded 会点在还没挂处理器的按钮上)
    for (let i = 0; i < navTimeout / 200; i++) {
      if (await walk.evalJs('!!document.querySelector("#login-user")').catch(() => false)) break
      await new Promise((r) => setTimeout(r, 200))
    }
    await walk.evalJs(
      `(()=>{const set=(el,v)=>{const s=Object.getOwnPropertyDescriptor(el.constructor.prototype,'value').set;s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}))};` +
        `set(document.querySelector('#login-user'), ${JSON.stringify(env.W_USER || 'admin')});` +
        `set(document.querySelector('#login-password'), ${JSON.stringify(env.W_PASS || 'oa@2026')});return 1})()`,
    )
    await shot('登录页')
    await walk.evalJs(`document.querySelector('button[type=submit]').click()`)
    // 等「登录这件事真的成了」而不是等固定时长: 路由离开 /login 算成, 屏上出了错误文案即算败。
    // (SRC 等的是登录请求发出 —— 它打的是真服务端; 本仓 mock 轨登录零网络, 所以看应用自己的信号)
    let logged = false
    let why = ''
    for (let i = 0; i < navTimeout / 200; i++) {
      const st = JSON.parse(await walk.evalJs(
        'JSON.stringify({p:location.pathname, e:(document.body.innerText.match(/账号或密码不正确[^\\n]*/)||[""])[0]})',
      ).catch(() => '{"p":"/login","e":"读取状态失败"}'))
      if (st.p !== '/login') { logged = true; break }
      if (st.e) { why = st.e; break }
      const bad = walk.apiBad.find((x) => x.includes('/auth/login'))
      if (bad) { why = `接口被拒 ${bad}`; break }
      await new Promise((r) => setTimeout(r, 200))
    }
    const via = walk.apiLog.find((x) => x.includes('/auth/login')) || '本地会话（mock 轨零网络）'
    if (!logged) {
      ok('登录页 → 进入应用', false, `${why || '一直停在 /login'}; 登录出口: ${via}`)
      console.log('\n登录没成就没有下一页可走, 先修这条。')
      await browser.close()
      process.exit(1)
    }
    ok('登录页 → 进入应用', true)
    await walk.ready({ timeout: navTimeout, minText, label: '登录后首屏' }).catch(() => {})
  } else {
    // 缺省注入会话过路由闸口: 走查要的是「每页渲染不崩」, 不重复测登录链（登录链走 LOGIN=1 与 auth-chain.test.ts）
    await walk.initScript(
      `localStorage.setItem('oa-copy.session', JSON.stringify({user:${JSON.stringify(env.W_USER || 'admin')},` +
        `name:${JSON.stringify(env.SESSION_NAME || '管理员')},role:${JSON.stringify(env.SESSION_ROLE || '管理员')}}))`,
    )
  }

  // 详情页的实参取自各自列表页的第一条链接
  const hrefs = await firstDetailHrefs(walk, base, plan.details)
  const only = (env.ONLY || '').split(',').map((s) => s.trim()).filter(Boolean)
  const targets = [
    ...plan.pages.map((p) => ({ title: p.title, path: p.path })),
    ...plan.details.map((d) => ({ title: d.title, path: hrefs[d.from], skipped: !hrefs[d.from] })),
  ].filter((t) => !only.length || only.some((o) => t.path === o || String(t.path || '').startsWith(o)))

  for (const t of targets) {
    if (t.skipped) {
      console.log(`  · ${t.title}: 列表页没有可点的详情链接, 跳过（不判红）`)
      continue
    }
    const label = `${t.title} ${t.path}`
    try {
      await gotoPage(walk, base, t.path)
      await walk.ready({ timeout: navTimeout, minText, label })
      ok(label, true)
      await shot(t.title)
    } catch (e) {
      ok(label, false, String(e.message).slice(0, 120))
      await shot(`${t.title}-失败`)
    }
  }

  // 登录前的 /api 401 是本应用正常噪音 (SRC 同款过滤); 挂起未回只报数 —— 那是代理/后端慢, 不是页面崩
  walk.apiLog.length = 0
  const errs = walk.realErrors()
  ok('全程无浏览器 JS 错误', errs.length === 0, errs.slice(0, 3).join(' | '))
  const net = walk.apiBad.filter((x) => !/401|登录已过期/.test(x))
  ok('全程无 4xx/5xx 接口', net.length === 0, net.slice(0, 3).join(' | '))
  if (walk.stuck) console.log(`  · ${walk.stuck} 个 /api 请求挂起未回（代理或后端慢，正文已停增即放行，不判红）`)

  console.log(
    fail
      ? `\n结果：${fail} 项未通过\n  ${bad.join('\n  ')}\n${wantShots ? `证据截图：${shotDir}\n` : ''}`
      : `\n结果：${targets.length} 页全部通过${wantShots ? `（截图 ${shotDir}/${ts}${tag}*）` : ''}\n`,
  )
  await browser.close()
  process.exit(fail ? 1 : 0)
}

/* 被测试 import 时只导纯函数, 不驱动浏览器 */
if (process.argv[1] && process.argv[1].endsWith('walk.mjs')) {
  main().catch((e) => {
    console.error(`走查未跑完: ${e.message}`)
    process.exit(2)
  })
}
