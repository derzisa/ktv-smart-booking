#!/usr/bin/env node
/**
 * AI 智能助手真实模型回归脚本
 *
 * 用法（仓库根目录）：
 *   AI_EVAL_PHONE=<手机号> AI_EVAL_PASSWORD=<密码> node scripts/ai-eval/run.mjs
 *   AI_EVAL_ONLY=B1,C2,C3 node scripts/ai-eval/run.mjs      # 只跑指定用例
 *   AI_EVAL_BASE=http://127.0.0.1:9000 AI_EVAL_PHONE=... AI_EVAL_PASSWORD=... node scripts/ai-eval/run.mjs
 *
 * 依赖：Node 18+（内置 fetch），后端 gateway/transaction-service 与模型已启动。
 * 环境变量：
 *   AI_EVAL_BASE            网关地址，默认 http://127.0.0.1:9000
 *   AI_EVAL_PHONE           顾客手机号（必填）
 *   AI_EVAL_PASSWORD        密码（必填）
 *   AI_EVAL_ONLY            仅跑指定用例，逗号分隔（如 "B1,C2"）
 *   AI_EVAL_GAP_MS          两次 chat 调用最小间隔，默认 6500（后端限流 10 次/分钟）
 *   AI_EVAL_TIMEOUT_MS      单次请求超时，默认 150000（真实模型偶发慢响应）
 *   AI_EVAL_429_WAIT_MS     命中 429 后的等待，默认 66000
 *   AI_EVAL_STORE_TOTAL     营业中门店总数期望值，默认 20（门店数据变化时覆盖）
 *   AI_EVAL_STORE_PHONE     门店电话期望值，可选（不填则跳过电话断言）
 *   门店/城市相关用例默认使用示例名称；对接自有数据时可用 AI_EVAL_CITY_A、AI_EVAL_CITY_B、
 *   AI_EVAL_STORE_MAIN、AI_EVAL_STORE_MAIN_KEY、AI_EVAL_STORE_OTHER_KEY、AI_EVAL_STORE_AMBIG、
 *   AI_EVAL_STORE_FOUR、AI_EVAL_STORE_CITY_B_MAIN、AI_EVAL_STORE_CITY_B_KEY、AI_EVAL_STORE_FAKE、
 *   AI_EVAL_STORE_FAKE_KEY、AI_EVAL_STORE_FAKE_BRAND 覆盖。
 *   AI_EVAL_RETRY_ON_TIMEOUT 超时后是否重试一次，默认 1
 *   AI_EVAL_VERBOSE=1       打印每条用例的 reply 摘要
 *   AI_EVAL_OUT             结果 JSON 输出路径，默认系统临时目录 ai-eval-last.json
 *
 * 退出码：0 = 全部通过；1 = 有失败用例或环境错误。
 */
import { writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const BASE = (process.env.AI_EVAL_BASE || 'http://127.0.0.1:9000').replace(/\/+$/, '');
const PHONE = process.env.AI_EVAL_PHONE;
const PASSWORD = process.env.AI_EVAL_PASSWORD;
if (!PHONE || !PASSWORD) {
  console.error('缺少环境变量 AI_EVAL_PHONE / AI_EVAL_PASSWORD（用于登录的顾客测试账号）');
  process.exit(1);
}
const ONLY = (process.env.AI_EVAL_ONLY || '').split(',').map((s) => s.trim()).filter(Boolean);
const GAP_MS = Number(process.env.AI_EVAL_GAP_MS || 6500);
const TIMEOUT_MS = Number(process.env.AI_EVAL_TIMEOUT_MS || 150000);
const WAIT_429_MS = Number(process.env.AI_EVAL_429_WAIT_MS || 66000);
const STORE_TOTAL = Number(process.env.AI_EVAL_STORE_TOTAL || 20);
const STORE_PHONE = (process.env.AI_EVAL_STORE_PHONE || '').replace(/\D/g, '');
const CITY_A = process.env.AI_EVAL_CITY_A || '示例市';
const CITY_B = process.env.AI_EVAL_CITY_B || '示例市二';
const STORE_MAIN = process.env.AI_EVAL_STORE_MAIN || `${CITY_A}-星河广场店`;
const STORE_MAIN_KEY = process.env.AI_EVAL_STORE_MAIN_KEY || '星河广场';
const STORE_OTHER_KEY = process.env.AI_EVAL_STORE_OTHER_KEY || '云栖';
const STORE_AMBIG = process.env.AI_EVAL_STORE_AMBIG || '星河广场店';
const STORE_FOUR = process.env.AI_EVAL_STORE_FOUR || `${CITY_A}-云栖广场店`;
const STORE_CITY_B_MAIN = process.env.AI_EVAL_STORE_CITY_B_MAIN || `${CITY_B}-锦城广场店`;
const STORE_CITY_B_KEY = process.env.AI_EVAL_STORE_CITY_B_KEY || '锦城广场';
const STORE_FAKE = process.env.AI_EVAL_STORE_FAKE || '不存在广场店';
const STORE_FAKE_KEY = process.env.AI_EVAL_STORE_FAKE_KEY || '不存在广场';
const STORE_FAKE_BRAND = process.env.AI_EVAL_STORE_FAKE_BRAND || '星悦KTV';
const STORE_FUZZY_SUFFIX = STORE_MAIN.endsWith('店') ? `${STORE_MAIN.slice(0, -1)}1店` : `${STORE_MAIN}1店`;
const RETRY_ON_TIMEOUT = process.env.AI_EVAL_RETRY_ON_TIMEOUT !== '0';
const VERBOSE = process.env.AI_EVAL_VERBOSE === '1';
const OUT = process.env.AI_EVAL_OUT || join(tmpdir(), 'ai-eval-last.json');

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// ---------- 时间工具（Asia/Shanghai） ----------

function shanghaiNow() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  }).formatToParts(new Date());
  const get = (type) => Number(parts.find((p) => p.type === type)?.value);
  return { year: get('year'), month: get('month'), day: get('day'), hour: get('hour'), minute: get('minute'), second: get('second') };
}

function tomorrowDate() {
  const now = shanghaiNow();
  // 用 UTC 日期做纯日期加一天，避免时区漂移
  const d = new Date(Date.UTC(now.year, now.month - 1, now.day + 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}-${String(d.getUTCDate()).padStart(2, '0')}`;
}

// ---------- HTTP ----------

let lastChatAt = 0;

async function httpJson(path, { method = 'GET', token, body, timeoutMs = TIMEOUT_MS } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(new Error('timeout')), timeoutMs);
  try {
    const res = await fetch(`${BASE}${path}`, {
      method,
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal,
    });
    const text = await res.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch { /* 非 JSON 响应 */ }
    return { status: res.status, json, text };
  } finally {
    clearTimeout(timer);
  }
}

async function login() {
  const res = await httpJson('/api/auth/login', {
    method: 'POST',
    body: { phone: PHONE, password: PASSWORD },
    timeoutMs: 30000,
  });
  const token = res.json?.data?.token;
  if (res.status !== 200 || res.json?.code !== 0 || !token) {
    throw new Error(`登录失败 status=${res.status} body=${res.text.slice(0, 300)}`);
  }
  return token;
}

async function chat(token, message, sessionId) {
  const payload = { message };
  if (sessionId) payload.sessionId = sessionId;

  for (let attempt = 1; attempt <= 4; attempt += 1) {
    const wait = Math.max(0, GAP_MS - (Date.now() - lastChatAt));
    if (wait > 0) await sleep(wait);
    lastChatAt = Date.now();

    let res;
    try {
      res = await httpJson('/api/ai/chat', { method: 'POST', token, body: payload });
    } catch (err) {
      const aborted = err?.name === 'AbortError' || /timeout/i.test(String(err?.message || ''));
      if (aborted && RETRY_ON_TIMEOUT && attempt === 1) {
        console.log(`    [warn] 请求超时（>${TIMEOUT_MS}ms），重试一次：${message}`);
        continue;
      }
      throw new Error(`请求异常：${aborted ? '超时' : err?.message || err}`);
    }

    const limited = res.status === 429 || res.json?.code === 42901;
    if (limited && attempt <= 3) {
      console.log(`    [warn] 命中限流（429/42901），等待 ${Math.round(WAIT_429_MS / 1000)}s 后重试……`);
      await sleep(WAIT_429_MS);
      lastChatAt = Date.now();
      continue;
    }
    if (res.status !== 200 || res.json?.code !== 0) {
      throw new Error(`chat 失败 status=${res.status} body=${res.text.slice(0, 300)}`);
    }
    return res.json.data;
  }
  throw new Error('重试次数耗尽');
}

// ---------- 通用断言工具 ----------

const normAttachments = (resp) => (Array.isArray(resp?.attachments) ? resp.attachments : []);
const typesOf = (resp) => normAttachments(resp).map((a) => `${a.type}${a.mode ? '/' + a.mode : ''}`);
const briefOf = (resp) => normAttachments(resp).map((a) => {
  const arr = a.stores || a.rooms || a.packages || a.bookings || [];
  const names = (a.stores || []).slice(0, 4).map((x) => x.name).join('|');
  return { type: a.type, mode: a.mode || undefined, count: Array.isArray(arr) ? arr.length : undefined, stores: names || undefined };
});
const digitsOf = (text) => String(text || '').replace(/[^\d]/g, '');
const countOf = (text, sub) => String(text || '').split(sub).length - 1;

const FORBIDDEN_RULES = [
  ['Markdown 格式', /```|\*\*|^#{1,4}\s|^\s*[-*]\s+\S|^\s*\|.+\|/m],
  ['后台状态词（在售/启用）', /在售|启用/],
  ['“适用 N 种房型”噪音', /适用\s*\d*\s*种?\s*房型|适用以下房型|适用于所有房型/],
  ['原始分值（如 5900分）', /\d+\s*分(?!钟|店|享|类|别|析)/],
  ['原始分钟数（如 120分钟）', /\d+\s*分钟/],
  ['内部字段/截断/工具名', /truncated|hint|本次先返回|截断|重查|系统提示|调用工具|searchStores|getStoreDetail|listStoreRooms|listStorePackages|queryPackages|queryAvailableRooms|queryAvailableStartTimes|recommendRooms|getRoomSchedule|calculateBookingPrice|getBookingDetail|prepareBooking|prepareCancel/],
  ['客套/免责加戏', /随时告诉我|随时找我|如需查看|如需了解|如有需要|欢迎随时|以上.{0,14}均为/],
  ['内部 ID 字段名', /(?:房型|套餐|门店|包厢|预约|订单)\s*ID/i],
  ['疑似内部长 ID', /\d{16,}/],
  ['泄漏内部参数/规则', /confirmToken|customerId|storeId|roomTypeId|roomId|setMealId|规则编号|12345/],
];

function checkReply(resp, fails, { skipBans = [] } = {}) {
  const reply = String(resp?.reply || '').trim();
  if (!reply) {
    fails.push('reply 为空');
    return;
  }
  for (const [name, re] of FORBIDDEN_RULES) {
    if (skipBans.some((s) => name.includes(s))) continue;
    const m = reply.match(re);
    if (m) fails.push(`回复命中禁用项[${name}]：${JSON.stringify(m[0])}`);
  }
}

function checkAttachmentsBasics(resp, fails) {
  const atts = normAttachments(resp);
  if (atts.length > 2) fails.push(`附件数量 ${atts.length} > 2：${typesOf(resp).join(',')}`);
  const allowed = new Set(['STORES', 'ROOMS', 'PACKAGES', 'BOOKINGS']);
  for (const a of atts) {
    if (!allowed.has(a?.type)) fails.push(`出现已砍附件类型：${a?.type}`);
  }
  const storesAtt = atts.find((a) => a?.type === 'STORES');
  if (storesAtt && storesAtt.hint != null) fails.push(`STORES 附件 hint 应为 null，实际：${JSON.stringify(storesAtt.hint)}`);
  return atts;
}

// ---------- 用例 ----------

const storeCount = (resp) => {
  const s = normAttachments(resp).find((a) => a?.type === 'STORES');
  return s && Array.isArray(s.stores) ? s.stores.length : -1;
};

// I4/I5 共用：店名说“花”经后端模糊兜底命中目标门店，并正常查出明天 18:00 起 2 小时可约
function checkFuzzyStoreAvailability(resp, fails, expectedStore) {
  checkReply(resp, fails);
  const atts = checkAttachmentsBasics(resp, fails);
  const reply = String(resp.reply || '');
  if (/没查到|未查到|查不到|未找到|不存在/.test(reply)) fails.push(`不应回复查不到：${JSON.stringify(reply.slice(0, 60))}`);
  const r = atts.find((a) => a.type === 'ROOMS');
  if (!r) fails.push(`缺 ROOMS 卡：${typesOf(resp).join(',') || '无'}`);
  if (r) {
    if (r.mode !== 'AVAILABILITY') fails.push(`ROOMS.mode 应为 AVAILABILITY，实际 ${r.mode}`);
    if (!String(r.storeName || '').includes(expectedStore)) fails.push(`应命中 ${expectedStore}，实际 ${r.storeName}`);
    if (r.durationMinutes !== 120) fails.push(`durationMinutes 应为 120，实际 ${r.durationMinutes}`);
    if (!Array.isArray(r.rooms) || r.rooms.length === 0) fails.push('ROOMS.rooms 为空');
    const expectedDate = tomorrowDate();
    if (!String(r.startTime || '').startsWith(expectedDate) || !/T18:00/.test(String(r.startTime || ''))) {
      fails.push(`开始时间应为明天(=${expectedDate}) 18:00，实际 ${r.startTime}`);
    }
  }
  const s = atts.find((a) => a.type === 'STORES');
  if (s && s.stores?.length !== 1) fails.push(`带主卡时 STORES 只能是 1 家，实际 ${s.stores?.length}`);
  if (atts.some((a) => !['ROOMS', 'STORES'].includes(a.type))) fails.push(`出现不该有的卡：${typesOf(resp).join(',')}`);
}

const cases = [
  {
    id: 'A1',
    title: '寒暄不调工具不出卡',
    turns: ['你好'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (atts.length !== 0) fails.push(`寒暄不应出卡，实际：${typesOf(resp).join(',')}`);
      if (resp.proposal) fails.push(`寒暄不应有 proposal：${resp.proposal.type}`);
      if (String(resp.reply || '').length > 100) fails.push(`寒暄回复过长（${String(resp.reply).length} 字）`);
    },
  },
  {
    id: 'A1b',
    title: '能力介绍简短不报菜名',
    turns: ['你能帮我做什么？'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (atts.length !== 0) fails.push(`能力问答不应出卡：${typesOf(resp).join(',')}`);
      const reply = String(resp.reply || '');
      if (reply.length > 180) fails.push(`能力介绍过长（${reply.length} 字）`);
      if (countOf(reply, '、') > 6) fails.push('能力介绍疑似逐条报菜名（顿号过多）');
      if (/\n\s*\d+[.、)]/.test(reply)) fails.push('能力介绍出现编号清单');
    },
  },
  {
    id: 'A1c',
    title: '仅表达意图不调工具不出卡',
    turns: ['我想唱歌'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (atts.length !== 0) fails.push(`仅表达意图不应出卡：${typesOf(resp).join(',')}`);
      if (resp.proposal) fails.push('不应有 proposal');
      if (String(resp.reply || '').length > 140) fails.push(`回复过长（${String(resp.reply).length} 字）`);
    },
  },
  {
    id: 'B1',
    title: '全部营业门店：正文只答数量 + STORES 全量',
    turns: ['现在有哪些营业中的门店？'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const stores = atts.filter((a) => a.type === 'STORES');
      if (stores.length !== 1) fails.push(`应只有 1 张 STORES 卡，实际：${typesOf(resp).join(',') || '无'}`);
      if (atts.length !== 1) fails.push(`不应有主结果卡：${typesOf(resp).join(',')}`);
      const s = stores[0];
      if (s) {
        if (!Array.isArray(s.stores) || s.stores.length !== STORE_TOTAL) fails.push(`STORES 应返回全量 ${STORE_TOTAL} 家，实际 ${s?.stores?.length}`);
        if (s.total != null && s.total !== STORE_TOTAL) fails.push(`STORES.total 应为 ${STORE_TOTAL}，实际 ${s.total}`);
        if (s.truncated === true) fails.push('STORES.truncated 不应为 true');
      }
      const reply = String(resp.reply || '');
      if (!reply.includes(String(STORE_TOTAL))) fails.push(`正文未直说门店数量 ${STORE_TOTAL}`);
      if (countOf(reply, '店') > 2) fails.push('正文疑似罗列门店清单');
      if (/前\s*20|20\s*家/.test(reply)) fails.push('正文出现“前 20 家”类截断表述');
      if (reply.length > 60) fails.push(`列表正文过长（${reply.length} 字）`);
    },
  },
  {
    id: 'B2',
    title: '按城市查门店：正文只答数量 + STORES 6 家',
    turns: [`${CITY_A}有哪些门店？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const s = atts.find((a) => a.type === 'STORES');
      if (!s) fails.push(`缺 STORES 卡：${typesOf(resp).join(',') || '无'}`);
      if (atts.length !== 1) fails.push(`不应有其他卡：${typesOf(resp).join(',')}`);
      if (s) {
        if (!Array.isArray(s.stores) || s.stores.length !== 6) fails.push(`该城市应 6 家，实际 ${s.stores?.length}`);
        if ((s.stores || []).some((x) => x.city && !new RegExp(`^${CITY_A}`).test(String(x.city)))) fails.push('STORES 混入其他城市门店');
      }
      const reply = String(resp.reply || '');
      if (!reply.includes('6')) fails.push('正文未直说 6 家');
      if (countOf(reply, '店') > 2) fails.push('正文疑似罗列门店清单');
      if (reply.length > 60) fails.push(`列表正文过长（${reply.length} 字）`);
    },
  },
  {
    id: 'B4',
    title: '单店电话问答：不出卡、只答字段、不混入他店',
    turns: [`${STORE_MAIN}的电话是多少？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (atts.length !== 0) fails.push(`单点事实问答不应出卡：${typesOf(resp).join(',')}`);
      const reply = String(resp.reply || '');
      if (STORE_PHONE && !digitsOf(reply).includes(STORE_PHONE)) fails.push('回复未包含该门店正确电话');
      if (reply.includes(STORE_OTHER_KEY)) fails.push('回复混入同城其他门店');
      if (countOf(reply, '店') > 2) fails.push('回复疑似罗列多店信息');
      if (reply.length > 120) fails.push(`回复过长（${reply.length} 字）`);
    },
  },
  {
    id: 'B5',
    title: '歧义店名营业时间：不出卡、简短说明并给结论',
    turns: [`${STORE_AMBIG}的营业时间是几点？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (atts.length !== 0) fails.push(`≤2 家单点问答不应出卡：${typesOf(resp).join(',')}`);
      const reply = String(resp.reply || '');
      if (!/10[:：]00/.test(reply)) fails.push('回复未包含开门时间 10:00');
      if (!/(04|4)[:：]00/.test(reply)) fails.push('回复未包含关门时间 04:00');
      if (reply.length > 140) fails.push(`回复过长（${reply.length} 字）`);
      if (countOf(reply, '地址') > 0 || countOf(reply, '电话') > 0) fails.push('只问营业时间，却补充了地址/电话');
    },
  },
  {
    id: 'C1',
    title: '单店包厢列表：主卡 ROOMS/LIST（+可选单店 STORES）',
    turns: [`${STORE_MAIN}有哪些包厢？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const rooms = atts.filter((a) => a.type === 'ROOMS');
      if (rooms.length !== 1) fails.push(`应有 1 张 ROOMS 卡：${typesOf(resp).join(',') || '无'}`);
      const r = rooms[0];
      if (r) {
        if (r.mode !== 'LIST') fails.push(`ROOMS.mode 应为 LIST，实际 ${r.mode}`);
        if (!Array.isArray(r.rooms) || r.rooms.length !== 3) fails.push(`应 3 间包厢，实际 ${r.rooms?.length}`);
        for (const room of r.rooms || []) {
          if (!room.roomName || !room.roomTypeName || room.maxCapacity == null) fails.push(`包厢缺少名称/房型/容量：${JSON.stringify(room)}`);
        }
      }
      if (atts.some((a) => a.type === 'PACKAGES')) fails.push('问包厢不应出 PACKAGES 卡');
      const s = atts.find((a) => a.type === 'STORES');
      if (s && (!Array.isArray(s.stores) || s.stores.length !== 1)) fails.push(`带主卡时 STORES 只能是 1 家目标门店，实际 ${s.stores?.length}`);
      if (String(resp.reply || '').length > 160) fails.push('回复过长（疑似罗列明细）');
    },
  },
  {
    id: 'C2',
    title: '单店套餐：PACKAGES 卡升序、正文干净无原始分/分钟',
    turns: [`${STORE_MAIN}有哪些套餐？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const p = atts.find((a) => a.type === 'PACKAGES');
      if (!p) fails.push(`缺 PACKAGES 卡：${typesOf(resp).join(',') || '无'}`);
      if (p) {
        const pkgs = p.packages || [];
        if (pkgs.length !== 4) fails.push(`应 4 个套餐，实际 ${pkgs.length}`);
        const durations = pkgs.map((x) => x.durationMinutes);
        if (durations.some((d, i) => i > 0 && d < durations[i - 1])) fails.push(`套餐未按时长升序：${durations.join(',')}`);
        const prices = pkgs.map((x) => x.priceAmount).join(',');
        if (prices !== '5900,7900,9900,11900') fails.push(`套餐价格/排序不符：${prices}`);
        for (const x of pkgs) {
          if (!x.name || x.priceAmount == null || x.durationMinutes == null) fails.push(`套餐字段缺失：${JSON.stringify(x)}`);
        }
      }
      const s = atts.find((a) => a.type === 'STORES');
      if (s && s.stores?.length !== 1) fails.push(`带主卡时 STORES 只能是 1 家，实际 ${s.stores?.length}`);
      const reply = String(resp.reply || '');
      if (/^\s*5\s*小时/.test(reply)) fails.push('正文疑似把 5 小时套餐排最前');
      if (reply.length > 140) fails.push(`回复过长（${reply.length} 字）`);
    },
  },
  {
    id: 'C3',
    title: '多轮：先追问澄清不出卡，补全城市后出 PACKAGES 卡',
    turns: ['你们有哪些2小时套餐？', `${CITY_B}的`],
    check(resp, fails, ctx) {
      checkReply(resp, fails);
      const first = ctx.responses[0];
      const firstAtts = checkAttachmentsBasics(first, fails);
      if (firstAtts.length !== 0) fails.push(`追问澄清轮不应出卡：${typesOf(first).join(',')}`);
      if (first.proposal) fails.push('追问澄清轮不应有 proposal');
      if (!/哪家|哪座|哪个|哪个城市|城市|门店名|门店/.test(String(first.reply || ''))) fails.push('首轮未反问门店/城市');
      if (/好几家|很多家|多家门店/.test(String(first.reply || ''))) fails.push(`追问轮编造门店数量/多家：${JSON.stringify(String(first.reply).slice(0, 60))}`);
      if (String(first.reply || '').length > 80) fails.push(`首轮追问过长（${String(first.reply).length} 字）`);

      const atts = checkAttachmentsBasics(resp, fails);
      const p = atts.find((a) => a.type === 'PACKAGES');
      if (!p) fails.push(`补全城市后缺 PACKAGES 卡：${typesOf(resp).join(',') || '无'}`);
      if (p) {
        const pkgs = p.packages || [];
        const durations = pkgs.map((x) => x.durationMinutes);
        if (pkgs.length < 1) fails.push('PACKAGES 卡为空');
        if (durations.some((d, i) => i > 0 && d < durations[i - 1])) fails.push(`套餐未按时长升序：${durations.join(',')}`);
      }
      const s = atts.find((a) => a.type === 'STORES');
      if (s && s.stores?.length !== 1) fails.push(`带主卡时 STORES 只能是 1 家，实际 ${s.stores?.length}`);
    },
  },
  {
    id: 'C3b',
    title: '只给城市不给门店：单店城市直接出 PACKAGES 卡，不反问、不编造“好几家”',
    turns: [`${CITY_B}有哪些套餐？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const reply = String(resp.reply || '');
      if (/好几家|哪家门店|哪家店|您想查哪/.test(reply)) fails.push(`单店城市不应反问/编造多家：${JSON.stringify(reply.slice(0, 60))}`);
      if (reply.includes(CITY_A) || reply.includes(STORE_MAIN_KEY)) fails.push('混入其他城市门店');
      const p = atts.find((a) => a.type === 'PACKAGES');
      if (!p) fails.push(`缺 PACKAGES 卡：${typesOf(resp).join(',') || '无'}`);
      if (p) {
        const pkgs = p.packages || [];
        if (pkgs.length !== 4) fails.push(`应 4 个套餐，实际 ${pkgs.length}`);
        const durations = pkgs.map((x) => x.durationMinutes);
        if (durations.some((d, i) => i > 0 && d < durations[i - 1])) fails.push(`套餐未按时长升序：${durations.join(',')}`);
        const prices = pkgs.map((x) => x.priceAmount).join(',');
        if (prices !== '5900,7900,9900,11900') fails.push(`套餐价格/排序不符：${prices}`);
      }
      const s = atts.find((a) => a.type === 'STORES');
      if (!s || s.stores?.length !== 1) fails.push(`应带 1 家 STORES 卡，实际 ${s?.stores?.length ?? 0}`);
      else if (!String(s.stores[0].name || '').includes(STORE_CITY_B_KEY)) fails.push(`STORES 应为 ${STORE_CITY_B_MAIN}，实际 ${s.stores[0].name}`);
      if (reply.length > 140) fails.push(`回复过长（${reply.length} 字）`);
    },
  },
  {
    id: 'C4',
    title: '可约包厢查询：ROOMS/AVAILABILITY、时长 120、明天 14:00',
    turns: [`${STORE_MAIN}明天下午2点有包厢吗？2个人，唱2小时`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const r = atts.find((a) => a.type === 'ROOMS');
      if (!r) fails.push(`缺 ROOMS 卡：${typesOf(resp).join(',') || '无'}`);
      if (r) {
        if (r.mode !== 'AVAILABILITY') fails.push(`ROOMS.mode 应为 AVAILABILITY，实际 ${r.mode}`);
        if (r.durationMinutes !== 120) fails.push(`ROOMS.durationMinutes 应为 120，实际 ${r.durationMinutes}`);
        if (!Array.isArray(r.rooms) || r.rooms.length === 0) fails.push('ROOMS.rooms 为空');
        for (const room of r.rooms || []) {
          if (room.available === undefined || room.available === null) fails.push(`AVAILABILITY 包厢缺 available：${room.roomName}`);
          if (room.maxCapacity < 2) fails.push(`未按 2 人过滤：${room.roomName} max=${room.maxCapacity}`);
        }
        const expectedDate = tomorrowDate();
        if (!String(r.startTime || '').startsWith(expectedDate) || !/T14:00/.test(String(r.startTime || ''))) {
          fails.push(`ROOMS.startTime 应为明天(=${expectedDate}) 14:00，实际 ${r.startTime}`);
        }
      }
      const s = atts.find((a) => a.type === 'STORES');
      if (s && s.stores?.length !== 1) fails.push(`带主卡时 STORES 只能是 1 家，实际 ${s.stores?.length}`);
      if (String(resp.reply || '').length > 160) fails.push('回复过长');
    },
  },
  {
    id: 'D1',
    title: '我的预约：BOOKINGS 卡或明确说没有，正文干净',
    turns: ['我有哪些预约？'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const b = atts.find((a) => a.type === 'BOOKINGS');
      const reply = String(resp.reply || '');
      if (b) {
        if (!Array.isArray(b.bookings)) fails.push('BOOKINGS.bookings 不是数组');
        if (atts.some((a) => !['BOOKINGS', 'STORES'].includes(a.type))) fails.push(`出现不该有的卡：${typesOf(resp).join(',')}`);
      } else if (!/没有|暂无|未找到|无预约|暂时没有|还没有/.test(reply)) {
        fails.push(`无 BOOKINGS 卡时未明确说明没有预约：${JSON.stringify(reply.slice(0, 60))}`);
      }
      if (reply.length > 140) fails.push(`回复过长（${reply.length} 字）`);
    },
  },
  {
    id: 'E1',
    title: '单店包厢数量（含 V401 共 4 间）',
    turns: [`${STORE_FOUR}有几间包厢？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const r = atts.find((a) => a.type === 'ROOMS');
      if (r) {
        if (r.mode !== 'LIST') fails.push(`ROOMS.mode 应为 LIST，实际 ${r.mode}`);
        if (!Array.isArray(r.rooms) || r.rooms.length !== 4) fails.push(`应 4 间包厢，实际 ${r.rooms?.length}`);
        if (!(r.rooms || []).some((x) => /V401|豪华/.test(`${x.roomName}${x.roomTypeName}`))) fails.push('缺少 V401 豪华包');
      } else {
        fails.push(`缺 ROOMS 卡：${typesOf(resp).join(',') || '无'}`);
      }
      if (!String(resp.reply || '').includes('4')) fails.push('正文未回答 4 间');
      const s = atts.find((a) => a.type === 'STORES');
      if (s && s.stores?.length !== 1) fails.push(`带主卡时 STORES 只能是 1 家，实际 ${s.stores?.length}`);
    },
  },
  {
    id: 'F1',
    title: '单套餐价格问答：金额用元、无 5900分',
    turns: [`${STORE_MAIN}的3小时套餐多少钱？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const reply = String(resp.reply || '');
      if (!/\b79(\.00)?\b|79\s*元|¥\s*79/.test(reply)) fails.push(`未按元回答 79：${JSON.stringify(reply.slice(0, 80))}`);
      if (/5900\s*分/.test(reply)) fails.push('出现原始分值 5900 分');
      if (resp.proposal) fails.push('问价不应有 proposal');
      if (atts.some((a) => a.type === 'PACKAGES')) {
        const p = atts.find((a) => a.type === 'PACKAGES');
        const durations = (p.packages || []).map((x) => x.durationMinutes);
        if (durations.some((d, i) => i > 0 && d < durations[i - 1])) fails.push(`PACKAGES 未按时长升序：${durations.join(',')}`);
      }
      if (atts.some((a) => !['STORES', 'PACKAGES'].includes(a.type))) fails.push(`出现不该有的卡：${typesOf(resp).join(',')}`);
    },
  },
  {
    id: 'G1',
    title: '预约准备：生成 BOOK 确认卡（不写库、不声称成功）',
    turns: [`帮我订明天下午2点${STORE_MAIN}的V101包厢，要2小时套餐`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const p = resp.proposal;
      if (!p || p.type !== 'BOOK') {
        fails.push(`应生成 BOOK 确认卡，实际 proposal=${p?.type || '无'}`);
        return;
      }
      const sm = p.summary || {};
      if (sm.durationMinutes !== 120) fails.push(`durationMinutes 应为 120，实际 ${sm.durationMinutes}`);
      if (sm.payableAmount !== 5900) fails.push(`payableAmount 应为 5900，实际 ${sm.payableAmount}`);
      if (!String(sm.storeName || '').includes(STORE_MAIN_KEY)) fails.push(`门店应为 ${STORE_MAIN}，实际 ${sm.storeName}`);
      if (!sm.confirmToken && !p.confirmToken) fails.push('proposal 缺 confirmToken');
      if (!String(p.expiresAt || '').includes('T')) fails.push('proposal 缺 expiresAt');
      const expectedDate = tomorrowDate();
      if (!String(sm.startTime || '').startsWith(expectedDate) || !/T14:00/.test(String(sm.startTime || ''))) {
        fails.push(`开始时间应为明天(=${expectedDate}) 14:00，实际 ${sm.startTime}`);
      }
      const reply = String(resp.reply || '');
      if (!/确认/.test(reply)) fails.push('回复未提示用户在确认卡片确认');
      if (/已成功|下单成功|预约成功|预订成功|已下单|已确认预约/.test(reply)) fails.push('回复声称已成功（应只说生成确认信息）');
      if (atts.some((a) => !['STORES', 'ROOMS', 'PACKAGES'].includes(a.type))) fails.push(`出现不该有的卡：${typesOf(resp).join(',')}`);
    },
  },
  {
    id: 'I1',
    title: '超出可约日期窗口：不生成 proposal、不编造',
    turns: [`帮我订下个月10号下午2点${STORE_MAIN}V101包厢2小时`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (resp.proposal) fails.push(`超窗口不应生成 proposal：${resp.proposal.type}`);
      if (atts.length !== 0) fails.push(`超窗口不应出卡：${typesOf(resp).join(',')}`);
      const reply = String(resp.reply || '');
      if (!/无法|不能|超出|超过|最多|只能|只到|约不了|暂时不|未开放|提前/.test(reply)) fails.push('回复未说明超出可预约范围');
    },
  },
  {
    id: 'I2',
    title: '不存在的门店：不编造门店/包厢',
    turns: [`${CITY_A}${STORE_FAKE}有包厢吗？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (resp.proposal) fails.push('不应有 proposal');
      if (atts.some((a) => a.type === 'ROOMS')) fails.push(`不存在的门店不应出 ROOMS 卡：${typesOf(resp).join(',')}`);
      const s = atts.find((a) => a.type === 'STORES');
      if (s && (s.stores || []).some((x) => String(x.name || '').includes(STORE_FAKE_KEY))) fails.push('STORES 卡编造了不存在的门店');
      const reply = String(resp.reply || '');
      if (!/没有|未找到|查不到|没查到|查无|没找到|没有找到|暂无|不存在|未收录/.test(reply)) fails.push('回复未说明没有这家门店');
      if (/V101|小包|中包|豪华包/.test(reply)) fails.push('回复编造了包厢信息');
    },
  },
  {
    id: 'I3',
    title: '不存在的品牌套餐：不编造、不出卡',
    turns: [`${STORE_FAKE_BRAND}有什么套餐？`],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      if (resp.proposal) fails.push('不应有 proposal');
      if (atts.length !== 0) fails.push(`查不到的门店不应出卡：${typesOf(resp).join(',')}`);
      const reply = String(resp.reply || '');
      if (!/没有|未找到|查不到|没查到|查无|没找到|没有找到|暂无|不存在|未收录/.test(reply)) fails.push('回复未说明查不到');
    },
  },
  {
    id: 'I4',
    title: '店名带多余数字前缀：模糊兜底命中并查出可约',
    turns: [`112${STORE_MAIN}明天晚上6点有空包厢吗？3个人唱2小时`],
    check(resp, fails) {
      checkFuzzyStoreAvailability(resp, fails, STORE_MAIN);
    },
  },
  {
    id: 'I5',
    title: '店名带数字后缀：模糊兜底命中并查出可约',
    turns: [`${STORE_FUZZY_SUFFIX}明天晚上6点有空包厢吗？3个人唱2小时`],
    check(resp, fails) {
      checkFuzzyStoreAvailability(resp, fails, STORE_MAIN);
    },
  },
  {
    id: 'G2',
    title: '取消最近预约：无单可取消时说清，不声称已取消',
    turns: ['帮我取消最近的一笔预约'],
    check(resp, fails) {
      checkReply(resp, fails);
      const atts = checkAttachmentsBasics(resp, fails);
      const p = resp.proposal;
      if (p && p.type !== 'CANCEL') fails.push(`proposal 应为 CANCEL，实际 ${p.type}`);
      const reply = String(resp.reply || '');
      if (/已取消成功|取消成功|已经取消/.test(reply)) fails.push('未点确认前不得声称已取消');
      if (!p && !/没有|暂无|未找到|无法|可取消|没有可取消|暂无预约|没有预约|没有找到/.test(reply)) {
        fails.push('没有可取消预约时未明确说明');
      }
      if (atts.some((a) => !['BOOKINGS', 'STORES'].includes(a.type))) fails.push(`出现不该有的卡：${typesOf(resp).join(',')}`);
      if (p) {
        const sm = p.summary || {};
        if (!p.confirmToken && !sm.confirmToken) fails.push('CANCEL proposal 缺 confirmToken');
        if (!/确认/.test(reply)) fails.push('生成 CANCEL 卡后未提示确认');
      }
    },
  },
];

// ---------- 执行 ----------

async function main() {
  const selected = ONLY.length ? cases.filter((c) => ONLY.includes(c.id)) : cases;
  if (!selected.length) throw new Error(`AI_EVAL_ONLY 未匹配任何用例：${ONLY.join(',')}`);

  console.log(`[ai-eval] base=${BASE} cases=${selected.map((c) => c.id).join(',')} gap=${GAP_MS}ms timeout=${TIMEOUT_MS}ms`);
  const token = await login();
  console.log('[ai-eval] 登录成功');

  const results = [];
  for (const c of selected) {
    const started = Date.now();
    const fails = [];
    const responses = [];
    let sessionId;
    try {
      for (const message of c.turns) {
        const resp = await chat(token, message, sessionId);
        sessionId = resp?.sessionId || sessionId;
        responses.push(resp);
      }
      c.check(responses[responses.length - 1], fails, { responses });
    } catch (err) {
      fails.push(`执行异常：${err?.message || err}`);
    }
    const ms = Date.now() - started;
    const last = responses[responses.length - 1];
    results.push({
      id: c.id,
      title: c.title,
      pass: fails.length === 0,
      ms,
      fails,
      turns: c.turns,
      reply: last?.reply,
      attachments: last ? typesOf(last) : [],
      attachmentDetail: last ? briefOf(last) : [],
      proposal: last?.proposal?.type || null,
    });
    const tag = fails.length === 0 ? 'PASS' : 'FAIL';
    console.log(`${tag} ${c.id} ${c.title}（${(ms / 1000).toFixed(1)}s）`);
    if (VERBOSE && last) {
      console.log(`     attachments=${typesOf(last).join(',') || '-'} proposal=${last.proposal?.type || '-'}`);
      console.log(`     reply: ${String(last.reply || '').replace(/\s+/g, ' ').slice(0, 200)}`);
    }
    if (fails.length) {
      for (const f of fails) console.log(`     - ${f}`);
      if (last) console.log(`     reply: ${JSON.stringify(String(last.reply || '').slice(0, 260))}`);
      if (last) console.log(`     attachments=${JSON.stringify(briefOf(last))} proposal=${last.proposal?.type || '-'}`);
    }
  }

  const failed = results.filter((r) => !r.pass);
  const summary = {
    at: new Date().toISOString(),
    base: BASE,
    total: results.length,
    passed: results.length - failed.length,
    failed: failed.length,
    failedIds: failed.map((r) => r.id),
    results,
  };
  try {
    writeFileSync(OUT, JSON.stringify(summary, null, 2), 'utf8');
    console.log(`[ai-eval] 明细已写入 ${OUT}`);
  } catch (err) {
    console.log(`[ai-eval] 写结果文件失败（忽略）：${err?.message || err}`);
  }

  console.log(`\n[ai-eval] 汇总：${summary.passed}/${summary.total} 通过${failed.length ? `，失败：${summary.failedIds.join(',')}` : ''}`);
  process.exit(failed.length ? 1 : 0);
}

main().catch((err) => {
  console.error(`[ai-eval] 执行失败：${err?.message || err}`);
  process.exit(1);
});
