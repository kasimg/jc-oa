/**
 * 说明书线 · 标注出图 —— 打开页面、给关键控件画红框+序号圆点、截成说明书配图。
 * 零依赖，基于 tests/helpers/cdp.mjs（与 walk 同一套无头浏览器启动/会话注入/等就绪逻辑）。
 *
 * 用法（仓库根目录）:
 *   node tools/manual-shot.mjs --url http://localhost:5184/customers \
 *     --out docs/shots/manual/customers-list.png \
 *     --session \
 *     --ann 'text=新增客户' --ann 'input[placeholder*="搜索"]'
 *
 * 参数:
 *   --url URL          要拍的页面（必填）
 *   --out PATH         输出 PNG（必填，目录自动建）
 *   --session          注入主站演示会话（免登录直进内页，等同 walk 的会话注入）
 *   --portal-session   注入门户演示会话（s0030/S-0030；拍前先确认该档在数据里有内容，空态自己换档）
 *   --storage 'k=v'    注入任意 localStorage（v 必须是合法 JSON），可重复
 *   --click '定位器'   截图前依次点击（开抽屉/弹窗/切页签），可重复
 *   --click-wait 毫秒  每次点击后的等待，默认 900
 *   --wait-text 文案   截图前等这句文案出现（15 秒超时判败，用于等弹窗真开）
 *   --scroll-bottom 选择器  把某滚动容器滚到底（拍弹窗内长列表），一次
 *   --scroll-into '定位器'  把标注目标滚进视野中央（弹窗内部滚动区里的底按钮用这个），可重复，先于标注执行
 *   --ann '定位器'     标注红框+序号圆点，按参数顺序编号，可重复，≤5
 *   --fullpage         整页长图（默认只拍首屏视口；标注元素在首屏外时用它）
 *   --width/--height   视口尺寸，默认 1280×800
 *   --settle 毫秒      截图前再等的缓冲，默认 500（图表动画收尾）
 *
 * 定位器两种写法：'text=界面文案'（取含该文案的最小可见元素）或 CSS 选择器。
 * 原则：找不到的定位器、首屏外的标注一律按失败退 1 并指名是哪一个 —— 宁可不交图，
 * 也不交标错位置的图（图先看后用是说明书线的纪律，本脚本只保证「框到了元素」）。
 * 退出码：0 成功；1 定位/等待失败；2 参数或浏览器起不来。
 */
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { Walk, openBrowser } from '../tests/helpers/cdp.mjs'

const wait = (ms) => new Promise((r) => setTimeout(r, ms))

/* ---- 参数 ---- */
const argv = process.argv.slice(2)
const opts = { width: 1280, height: 800, clickWait: 900, settle: 500, anns: [], clicks: [], storage: [] }
for (let i = 0; i < argv.length; i++) {
  const a = argv[i]
  if (a === '--url') opts.url = argv[++i]
  else if (a === '--out') opts.out = argv[++i]
  else if (a === '--session') opts.session = true
  else if (a === '--portal-session') opts.portal = true
  else if (a === '--storage') opts.storage.push(argv[++i])
  else if (a === '--click') opts.clicks.push(argv[++i])
  else if (a === '--click-wait') opts.clickWait = +argv[++i]
  else if (a === '--wait-text') opts.waitText = argv[++i]
  else if (a === '--scroll-bottom') opts.scrollBottom = argv[++i]
  else if (a === '--scroll-into') (opts.scrollInto ||= []).push(argv[++i])
  else if (a === '--ann') opts.anns.push(argv[++i])
  else if (a === '--fullpage') opts.fullpage = true
  else if (a === '--width') opts.width = +argv[++i]
  else if (a === '--height') opts.height = +argv[++i]
  else if (a === '--settle') opts.settle = +argv[++i]
  else { console.error(`未知参数: ${a}`); process.exit(2) }
}
if (!opts.url || !opts.out) { console.error('必须提供 --url 与 --out（用法见文件头注释）'); process.exit(2) }
if (opts.anns.length > 5) { console.error('每图最多 5 处标注（说明书配图规范）'); process.exit(2) }

/* ---- 会话注入（每次导航前写 localStorage，同 walk 的路由闸口过法） ---- */
const items = [...opts.storage]
if (opts.session) items.push(`oa-copy.session=${JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' })}`)
if (opts.portal) items.push(`oa-copy.portal-session=${JSON.stringify({ user: 's0030', name: '演示供应商', sid: 'S-0030' })}`)
const initSource = items
  .map((it) => {
    const eq = it.indexOf('=')
    if (eq < 0) throw new Error(`--storage 缺等号: ${it}`)
    const k = it.slice(0, eq)
    const v = it.slice(eq + 1)
    JSON.parse(v) // JSON 不合法在这里就抛，别等页面里静默坏
    return `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(v)})`
  })
  .join('\n')

/* ---- 页内找元素：text= 取「直接含该文字的最小可见元素」，CSS 走 querySelector ---- */
const FIND_FN = `(sel) => {
  const vis = (el) => { const r = el.getBoundingClientRect(); return r.width > 1 && r.height > 1 }
  let els = []
  if (sel.startsWith('text=')) {
    const t = sel.slice(5)
    els = [...document.querySelectorAll('body *')].filter((el) =>
      vis(el) && [...el.childNodes].some((n) => n.nodeType === 3 && n.textContent.includes(t)))
    if (!els.length)
      els = [...document.querySelectorAll('body *')].filter((el) => vis(el) && el.textContent.trim() === t)
    if (!els.length)
      els = [...document.querySelectorAll('body *')].filter((el) =>
        vis(el) && el.textContent.includes(t) && el.textContent.trim().length <= t.length + 30)
  } else {
    try { els = [...document.querySelectorAll(sel)].filter(vis) } catch { return null }
  }
  if (!els.length) return null
  els.sort((a, b) => {
    const ra = a.getBoundingClientRect(), rb = b.getBoundingClientRect()
    return ra.width * ra.height - rb.width * rb.height
  })
  return els[0]
}`

let browser = null
try {
  browser = await openBrowser({ width: opts.width, height: opts.height })
  const walk = await new Walk(browser, { width: opts.width, height: opts.height }).open()
  if (initSource) await walk.initScript(initSource)
  await walk.goto(opts.url)
  await walk.ready({ timeout: 30000, minText: 80, label: opts.url })

  for (const sel of opts.clicks) {
    const ok = await walk.evalJs(`(() => { const find = ${FIND_FN}; const el = find(${JSON.stringify(sel)}); if (!el) return false; el.click(); return true })()`)
    if (!ok) throw new Error(`--click 目标没找到: ${sel}`)
    await wait(opts.clickWait)
  }
  // 修 bug（M31）：文案等待原先排在 --click 之前，「等弹窗真开」按头注释语义应发生在点击之后，否则弹窗类 wait-text 必然超时
  if (opts.waitText) {
    let hit = false
    for (let i = 0; i < 75; i++) {
      if (await walk.evalJs(`document.body.innerText.includes(${JSON.stringify(opts.waitText)})`).catch(() => false)) { hit = true; break }
      await wait(200)
    }
    if (!hit) throw new Error(`等待文案超时: ${opts.waitText}（弹窗没开？先核对 --click 的定位器）`)
  }
  if (opts.scrollBottom) {
    const ok = await walk.evalJs(`(() => { const el = document.querySelector(${JSON.stringify(opts.scrollBottom)}); if (!el) return false; el.scrollTop = el.scrollHeight; return true })()`)
    if (!ok) throw new Error(`--scroll-bottom 容器没找到: ${opts.scrollBottom}`)
  }
  for (const sel of opts.scrollInto || []) {
    const ok = await walk.evalJs(`(() => { const find = ${FIND_FN}; const el = find(${JSON.stringify(sel)}); if (!el) return false; el.scrollIntoView({ block: 'center' }); return true })()`)
    if (!ok) throw new Error(`--scroll-into 目标没找到: ${sel}`)
    await wait(400)
  }

  /* 视口模式固定从页顶拍：先回顶再量，坐标才可复现（用了 --scroll-into 则不回顶，滚到哪儿拍哪儿） */
  if (!(opts.scrollInto || []).length) {
    await walk.evalJs('window.scrollTo(0, 0)')
    await wait(150)
  }

  /* 量标注元素 */
  const measured = JSON.parse(await walk.evalJs(`(() => {
    const find = ${FIND_FN}
    const out = []
    for (const sel of ${JSON.stringify(opts.anns)}) {
      const el = find(sel)
      if (!el) { out.push({ sel, found: false }); continue }
      const r = el.getBoundingClientRect()
      out.push({ sel, found: true, x: r.x, y: r.y, w: r.width, h: r.height, sx: window.scrollX, sy: window.scrollY })
    }
    return JSON.stringify(out)
  })()`))
  const missed = measured.filter((m) => !m.found)
  if (missed.length) throw new Error(`标注目标没找到: ${missed.map((m) => m.sel).join(' ; ')}`)

  const vw = opts.width
  const vh = opts.height
  const rects = measured.map((m) => {
    if (opts.fullpage) return { ...m, x: m.x + m.sx, y: m.y + m.sy }
    if (m.x < -2 || m.y < -2 || m.x + m.w > vw + 2 || m.y + m.h > vh + 2)
      throw new Error(`标注元素不在首屏: ${m.sel} —— 元素在视口外/下方，改用 --fullpage 或先 --click 把它带进视野`)
    return m
  })

  /* 画红框+序号圆点（SVG 覆盖层，pointer-events 关掉不拦页面） */
  const svgW = opts.fullpage ? Math.max(vw, ...rects.map((r) => r.x + r.w + 20)) : vw
  const svgH = opts.fullpage ? Math.max(vh, ...rects.map((r) => r.y + r.h + 20)) : vh
  const parts = []
  rects.forEach((r, i) => {
    const n = i + 1
    parts.push(`<rect x="${(r.x - 3).toFixed(1)}" y="${(r.y - 3).toFixed(1)}" width="${(r.w + 6).toFixed(1)}" height="${(r.h + 6).toFixed(1)}" rx="6" fill="none" stroke="#dc2626" stroke-width="2.5"/>`)
    const cx = Math.max(r.x - 3, 14)
    const cy = Math.max(r.y - 3, 14)
    parts.push(`<circle cx="${cx.toFixed(1)}" cy="${cy.toFixed(1)}" r="11" fill="#dc2626" stroke="#ffffff" stroke-width="2"/>`)
    parts.push(`<text x="${cx.toFixed(1)}" y="${cy.toFixed(1)}" text-anchor="middle" dominant-baseline="central" font-family="system-ui,sans-serif" font-size="13" font-weight="700" fill="#ffffff">${n}</text>`)
  })
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${svgW}" height="${svgH}">${parts.join('')}</svg>`
  await walk.evalJs(`(() => {
    const d = document.createElement('div')
    d.id = 'oa-shot-ann'
    d.style.cssText = 'position:${opts.fullpage ? 'absolute' : 'fixed'};left:0;top:0;width:${svgW}px;height:${svgH}px;pointer-events:none;z-index:2147483647'
    d.innerHTML = ${JSON.stringify(svg)}
    document.body.appendChild(d)
    return 1
  })()`)
  await wait(opts.settle)

  mkdirSync(dirname(resolve(opts.out)), { recursive: true })
  const { data } = await walk.s('Page.captureScreenshot', { format: 'png', captureBeyondViewport: !!opts.fullpage })
  writeFileSync(opts.out, Buffer.from(data, 'base64'))
  console.log(`已保存: ${opts.out}（${svgW}×${svgH}${opts.fullpage ? ' 整页' : ' 视口'}，标注 ${rects.length}/${opts.anns.length} 处）`)
  process.exit(0)
} catch (e) {
  console.error(`出图失败: ${e.message}`)
  process.exit(1)
} finally {
  if (browser) await browser.close()
}
