import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import type {
  BookingCreationAcceptedVO,
  BookingCreationStatusVO,
  BookingCreatedVO,
} from '@/types/booking'
import type {
  AiAttachment,
  AiBookProposal,
  AiCancelProposal,
  AiChatCancelRequest,
  AiChatRequest,
  AiChatResponse,
  AiProposal,
  AiStoreItem,
} from '@/types/ai'
import type { MockHandler, MockResult } from './scenario'
import { bookingMockHandlers } from './booking.mock'

dayjs.extend(utc)
dayjs.extend(timezone)
dayjs.tz.setDefault('Asia/Shanghai')

const TZ = 'Asia/Shanghai'
const CONFIRM_TTL_MS = 5 * 60 * 1000
const BOOK_TOKEN = 'mock-token-book'
const CANCEL_TOKEN = 'mock-token-cancel'
const SLOW_CANCEL_DELAY_MS = 12_000

const consumedTokens = new Set<string>()
const pendingAiAsync = new Map<string, { polls: number; booking: BookingCreatedVO }>()
let bookingSeq = 0
const cancelledMockTurns = new Set<string>()

function flag(name: string): boolean {
  if (typeof window === 'undefined') {
    return false
  }
  return new URLSearchParams(window.location.search).get(name) === '1'
}

function queryParam(name: string): string | null {
  if (typeof window === 'undefined') {
    return null
  }
  return new URLSearchParams(window.location.search).get(name)
}

function parseBody<T>(config: { data?: unknown }): T | null {
  if (typeof config.data === 'string') {
    try {
      return JSON.parse(config.data) as T
    } catch {
      return null
    }
  }
  if (config.data && typeof config.data === 'object') {
    return config.data as T
  }
  return null
}

function traceMock(entry: Record<string, unknown>): void {
  if (typeof window === 'undefined') {
    return
  }
  const w = window as unknown as { __AI_MOCK_TRACE__?: Array<Record<string, unknown>> }
  if (!Array.isArray(w.__AI_MOCK_TRACE__)) {
    w.__AI_MOCK_TRACE__ = []
  }
  w.__AI_MOCK_TRACE__.push({ ...entry, at: Date.now() })
}

function expiresAt(): string {
  return dayjs()
    .tz(TZ)
    .add(flag('mockAiShortExpiry') ? 4 : CONFIRM_TTL_MS / 1000, 'second')
    .format('YYYY-MM-DDTHH:mm:ss+08:00')
}

function futureIso(hour: number, minute = 0, dayOffset = 1): string {
  return dayjs()
    .tz(TZ)
    .add(dayOffset, 'day')
    .hour(hour)
    .minute(minute)
    .second(0)
    .format('YYYY-MM-DDTHH:mm:ss+08:00')
}

function bookProposal(): AiBookProposal {
  consumedTokens.delete(BOOK_TOKEN)
  const start = dayjs().tz(TZ).add(1, 'day').hour(19).minute(0).second(0)
  const end = start.add(120, 'minute')
  return {
    type: 'BOOK',
    confirmToken: BOOK_TOKEN,
    expiresAt: expiresAt(),
    summary: {
      storeName: '示例·南昌云栖广场店',
      roomName: 'V101',
      roomTypeName: '小包',
      setMealName: '2小时套餐',
      startTime: start.format('YYYY-MM-DDTHH:mm:ss+08:00'),
      endTime: end.format('YYYY-MM-DDTHH:mm:ss+08:00'),
      durationMinutes: 120,
      payableAmount: 5900,
    },
  }
}

function cancelProposal(): AiCancelProposal {
  consumedTokens.delete(CANCEL_TOKEN)
  const start = dayjs().tz(TZ).add(1, 'day').hour(19).minute(0).second(0)
  return {
    type: 'CANCEL',
    confirmToken: CANCEL_TOKEN,
    expiresAt: expiresAt(),
    summary: {
      bookingId: '7000000000000001',
      bookingNo: 'BK202612260001',
      storeName: '示例·南昌云栖广场店',
      roomName: 'V101',
      startTime: start.format('YYYY-MM-DDTHH:mm:ss+08:00'),
      bookingStatus: 'CONFIRMED',
    },
  }
}

/** 示例门店池（仅用于本地 mock 与演示，非真实数据） */
const MOCK_STORE_POOL: AiStoreItem[] = [
  { id: '1001', name: '示例·南昌星河广场店', city: '南昌市', district: '示例区', address: '示例路 1 号 3 层', contactNumber: '000-0000-0001', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1002', name: '示例·南昌云栖广场店', city: '南昌市', district: '示例区', address: '示例路 2 号 4 层', contactNumber: '000-0000-0002', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1003', name: '示例·南昌锦城广场店', city: '南昌市', district: '示例区', address: '示例路 3 号 5 层', contactNumber: '000-0000-0003', openTime: '10:00:00', closeTime: '04:00:00', status: 'OPEN' },
  { id: '1004', name: '示例·南昌枫林广场店', city: '南昌市', district: '示例区', address: '示例路 4 号 2 层', contactNumber: null, openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1005', name: '示例·南昌青岚广场店', city: '南昌市', district: '示例区', address: '示例路 5 号 2 层', contactNumber: '000-0000-0005', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1006', name: '示例·南昌望江广场店', city: '南昌市', district: '示例区', address: '示例路 6 号 1 层', contactNumber: '000-0000-0006', openTime: '11:00:00', closeTime: '01:00:00', status: 'OPEN' },
  { id: '1007', name: '示例·杭州云溪广场店', city: '杭州市', district: '示例区', address: '示例路 7 号 3 层', contactNumber: null, openTime: '10:00:00', closeTime: '03:00:00', status: 'OPEN' },
  { id: '1008', name: '示例·深圳澜庭广场店', city: '深圳市', district: '示例区', address: '示例路 8 号 2 层', contactNumber: '000-0000-0008', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1009', name: '示例·深圳松湖广场店', city: '深圳市', district: '示例区', address: '示例路 9 号 2 层', contactNumber: '000-0000-0009', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1010', name: '示例·广州晴川广场店', city: '广州市', district: '示例区', address: '示例路 10 号 3 层', contactNumber: '000-0000-0010', openTime: '11:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1011', name: '示例·广州听雨广场店', city: '广州市', district: '示例区', address: '示例路 11 号 2 层', contactNumber: null, openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1012', name: '示例·武汉观山广场店', city: '武汉市', district: '示例区', address: '示例路 12 号 3 层', contactNumber: '000-0000-0012', openTime: '10:00:00', closeTime: '03:00:00', status: 'OPEN' },
  { id: '1013', name: '示例·武汉明月广场店', city: '武汉市', district: '示例区', address: '示例路 13 号 4 层', contactNumber: null, openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1014', name: '示例·长沙清风广场店', city: '长沙市', district: '示例区', address: '示例路 14 号 5 层', contactNumber: '000-0000-0014', openTime: '10:00:00', closeTime: '03:00:00', status: 'CLOSED' },
  { id: '1015', name: '示例·长沙临江广场店', city: '长沙市', district: '示例区', address: '示例路 15 号 3 层', contactNumber: null, openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1016', name: '示例·西安映月广场店', city: '西安市', district: '示例区', address: '示例路 16 号 4 层', contactNumber: '000-0000-0016', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1017', name: '示例·西安星辰广场店', city: '西安市', district: '示例区', address: '示例路 17 号 2 层', contactNumber: null, openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1018', name: '示例·南京悦动广场店', city: '南京市', district: '示例区', address: '示例路 18 号 2 层', contactNumber: '000-0000-0018', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
  { id: '1019', name: '示例·成都芳华广场店', city: '成都市', district: '示例区', address: '示例路 19 号 2 层', contactNumber: null, openTime: '11:00:00', closeTime: '01:00:00', status: 'OPEN' },
  { id: '1020', name: '示例·重庆晴岚广场店', city: '重庆市', district: '示例区', address: '示例路 20 号 2 层', contactNumber: '000-0000-0020', openTime: '10:00:00', closeTime: '02:00:00', status: 'OPEN' },
]

function storesAttachment(
  empty = false,
  options: { ncOnly?: boolean; truncated?: boolean } = {},
): AiAttachment {
  const source = options.ncOnly ? MOCK_STORE_POOL.slice(0, 6) : MOCK_STORE_POOL.slice(0, 20)
  return {
    type: 'STORES',
    stores: empty ? [] : source,
    total: empty ? 0 : options.ncOnly ? 6 : 20,
    truncated: empty ? false : options.truncated ?? !options.ncOnly,
    // 故意带内部 hint，验证前端绝不展示 hint 与 footer 小字
    hint: empty
      ? '内部提示：可重新调用 searchStores 工具'
      : '结果已截断（共 20 家）：请重新调用 searchStores 工具并传入 city 字段',
  }
}

function roomsAttachment(mode: 'LIST' | 'AVAILABILITY'): AiAttachment {
  const base = [
    { roomId: 'rm-mock-101', roomName: 'V101', roomTypeId: 'rt-1', roomTypeName: '小包', minCapacity: 2, maxCapacity: 4 },
    { roomId: 'rm-mock-201', roomName: 'V201', roomTypeId: 'rt-2', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
    { roomId: 'rm-mock-301', roomName: 'V301', roomTypeId: 'rt-3', roomTypeName: '大包', minCapacity: 6, maxCapacity: 10 },
    { roomId: 'rm-mock-104', roomName: 'V102', roomTypeId: 'rt-1', roomTypeName: '小包', minCapacity: 2, maxCapacity: 4 },
    { roomId: 'rm-mock-204', roomName: 'V202', roomTypeId: 'rt-2', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
    { roomId: 'rm-mock-302', roomName: 'V302', roomTypeId: 'rt-3', roomTypeName: '大包', minCapacity: 6, maxCapacity: 10 },
    { roomId: 'rm-mock-303', roomName: 'V303', roomTypeId: 'rt-3', roomTypeName: '豪华大包', minCapacity: 8, maxCapacity: 14 },
    { roomId: 'rm-mock-105', roomName: 'V105', roomTypeId: 'rt-1', roomTypeName: '小包', minCapacity: 2, maxCapacity: 4 },
  ]
  const common = {
    type: 'ROOMS' as const,
    mode,
    storeId: '1002',
    storeName: '示例·南昌云栖广场店',
    totalRooms: 8,
  }
  if (mode === 'LIST') {
    return { ...common, rooms: base }
  }
  const flags: Array<{ available: boolean; reason: string | null }> = [
    { available: true, reason: null },
    { available: false, reason: 'OCCUPIED' },
    { available: true, reason: null },
    { available: true, reason: null },
    { available: false, reason: 'CLOSED' },
    { available: true, reason: null },
    { available: false, reason: 'OCCUPIED' },
    { available: true, reason: null },
  ]
  return {
    ...common,
    startTime: futureIso(19, 0, 1),
    endTime: futureIso(21, 0, 1),
    durationMinutes: 120,
    availableCount: 5,
    rooms: base.map((r, i) => ({ ...r, available: flags[i].available, reason: flags[i].reason })),
  }
}

/** 故意乱序 + 带 roomTypeIds，验证前端按 durationMinutes 升序且只显示名称+价格 */
function packagesAttachment(): AiAttachment {
  return {
    type: 'PACKAGES',
    storeName: '示例·南昌云栖广场店',
    total: 4,
    packages: [
      { id: '920000000000000004', name: '4小时套餐', priceAmount: 9900, durationMinutes: 240, roomTypeIds: ['rt-1', 'rt-2'] },
      { id: '920000000000000001', name: '2小时套餐', priceAmount: 5900, durationMinutes: 120, roomTypeIds: ['rt-1', 'rt-2', 'rt-3'] },
      { id: 'pkg-mock-5', name: '5小时套餐', priceAmount: 11900, durationMinutes: 300, roomTypeIds: ['rt-2'] },
      { id: '920000000000000002', name: '3小时套餐', priceAmount: 7900, durationMinutes: 180, roomTypeIds: ['rt-1'] },
    ],
  }
}

function bookingsAttachment(): AiAttachment {
  return {
    type: 'BOOKINGS',
    total: 5,
    bookings: [
      {
        bookingId: '7000000000000001',
        bookingNo: 'BK2026122600001',
        storeName: '示例·南昌云栖广场店',
        roomName: 'V101',
        roomTypeName: '小包',
        setMealName: '2小时套餐',
        startTime: futureIso(19, 0, 1),
        endTime: futureIso(21, 0, 1),
        bookingStatus: 'PENDING_PAYMENT',
        paymentStatus: 'PENDING_PAYMENT',
        payableAmount: 5900,
        expiresAt: futureIso(19, 15, 1),
      },
      {
        bookingId: '7000000000000002',
        bookingNo: 'BK2026122600002',
        storeName: '示例·南昌星河广场店',
        roomName: 'V201',
        roomTypeName: '中包',
        setMealName: '3小时套餐',
        startTime: futureIso(14, 0, 2),
        endTime: futureIso(17, 0, 2),
        bookingStatus: 'CONFIRMED',
        paymentStatus: 'PAID',
        payableAmount: 7900,
        expiresAt: null,
      },
      {
        bookingId: '7000000000000003',
        bookingNo: 'BK2026122600003',
        storeName: '示例·南昌锦城广场店',
        roomName: 'V301',
        roomTypeName: '大包',
        setMealName: '4小时套餐',
        startTime: futureIso(20, 0, 3),
        endTime: futureIso(0, 0, 4),
        bookingStatus: 'CONFIRMED',
        paymentStatus: 'PAID',
        payableAmount: 9900,
        expiresAt: null,
      },
      {
        bookingId: '7000000000000004',
        bookingNo: 'BK2026122500004',
        storeName: '示例·南昌云栖广场店',
        roomName: 'V101',
        roomTypeName: '小包',
        setMealName: '2小时套餐',
        startTime: '2026-12-25T14:00:00+08:00',
        endTime: '2026-12-25T16:00:00+08:00',
        bookingStatus: 'COMPLETED',
        paymentStatus: 'PAID',
        payableAmount: 5900,
        expiresAt: null,
      },
      {
        bookingId: '7000000000000005',
        bookingNo: 'BK2026122400005',
        storeName: '示例·南昌枫林广场店',
        roomName: 'V201',
        roomTypeName: '中包',
        setMealName: '2小时套餐',
        startTime: '2026-12-24T18:00:00+08:00',
        endTime: '2026-12-24T20:00:00+08:00',
        bookingStatus: 'CANCELLED',
        paymentStatus: 'CLOSED',
        payableAmount: 5900,
        expiresAt: null,
      },
    ],
  }
}

interface ChatPayload {
  reply: string
  proposal: AiProposal | null
  attachments: AiAttachment[]
}

function buildByScene(scene: string): ChatPayload | null {
  switch (scene) {
    case 'stores':
      return { reply: '门店列表如下：', proposal: null, attachments: [storesAttachment(false)] }
    case 'stores-nc6':
      return { reply: '南昌目前共有 6 家门店：', proposal: null, attachments: [storesAttachment(false, { ncOnly: true })] }
    case 'stores-all':
      return { reply: '门店列表如下：', proposal: null, attachments: [storesAttachment(false, { truncated: false })] }
    case 'stores-empty':
      return { reply: '未找到匹配门店。', proposal: null, attachments: [storesAttachment(true)] }
    case 'rooms-list':
      return { reply: '包厢列表如下：', proposal: null, attachments: [roomsAttachment('LIST')] }
    case 'rooms-availability':
      return { reply: '该时段可约 5 间：', proposal: null, attachments: [roomsAttachment('AVAILABILITY')] }
    case 'packages':
      return { reply: '套餐列表如下：', proposal: null, attachments: [packagesAttachment()] }
    case 'bookings':
      return { reply: '你最近有 5 条预约：', proposal: null, attachments: [bookingsAttachment()] }
    case 'book':
      return { reply: '已准备好预约，请核对后确认。', proposal: bookProposal(), attachments: [] }
    case 'cancel':
      return { reply: '请确认是否取消该预约。', proposal: cancelProposal(), attachments: [] }
    case 'multi':
      // v4.4 卡片收敛规则：最多 1 张 STORES + 1 张主结果卡（共 2 张）
      return {
        reply: '门店与套餐信息如下：',
        proposal: null,
        attachments: [storesAttachment(false, { ncOnly: true }), packagesAttachment()],
      }
    default:
      return null
  }
}

function matchByText(text: string): ChatPayload {
  const sceneParam = queryParam('mockAiScene')
  if (sceneParam) {
    const byScene = buildByScene(sceneParam)
    if (byScene) return byScene
  }
  if (text.includes('取消')) return buildByScene('cancel') as ChatPayload
  if (/我的|待支付|最近的预订/.test(text) && /预约|预订/.test(text)) {
    return buildByScene('bookings') as ChatPayload
  }
  if (text.includes('套餐')) return buildByScene('packages') as ChatPayload
  if (/有包厢吗|有空包厢吗|包厢可约/.test(text)) return buildByScene('rooms-availability') as ChatPayload
  if (/有哪些包厢|包厢房型|哪些包厢/.test(text)) return buildByScene('rooms-list') as ChatPayload
  if (/预订|预约|就订/.test(text)) return buildByScene('book') as ChatPayload
  if (text.includes('南昌') && text.includes('门店')) return buildByScene('stores-nc6') as ChatPayload
  if (/门店|在哪里|KTV/.test(text)) return buildByScene('stores') as ChatPayload
  return {
    reply: '告诉我门店、时间和人数，我可以帮你查门店、看包厢、选套餐、查可约或准备预约。',
    proposal: null,
    attachments: [],
  }
}

const aiChatHandler: MockHandler = (config) => {
  if (flag('mockAiFail')) {
    return {
      httpStatus: 503,
      code: 50301,
      message: 'AI 不可用，请稍后再试',
      delay: 400,
    }
  }
  if (flag('mockAiRateLimit')) {
    return {
      httpStatus: 429,
      code: 42901,
      message: 'AI 调用过于频繁，请稍后再试',
      delay: 300,
    }
  }

  const body = parseBody<AiChatRequest>(config)
  if (!body || typeof body.message !== 'string' || body.message.trim() === '') {
    return { httpStatus: 400, code: 40001, message: 'message 不能为空', delay: 150 }
  }
  if (body.message.length > 500) {
    return { httpStatus: 400, code: 40001, message: 'message 不能超过 500 字', delay: 150 }
  }

  const text = body.message.trim()
  const payload = matchByText(text)
  const attachments = payload.attachments.length ? payload.attachments.slice(0, 4) : null
  const data: AiChatResponse = {
    sessionId: body.sessionId || 'mock-ai-session-1',
    reply: payload.reply,
    proposal: payload.proposal,
    attachments,
  }
  traceMock({
    kind: 'chat',
    turnId: body.turnId ?? null,
    message: text,
    hasSignal: Boolean(config.signal),
  })
  const isSlow = flag('mockAiSlow') || flag('mockAiCancelSlow')
  const delay = flag('mockAiCancelSlow') ? SLOW_CANCEL_DELAY_MS : isSlow ? 1800 : 450
  if (body.turnId && cancelledMockTurns.has(body.turnId)) {
    return {
      code: 0,
      message: 'OK',
      data: { ...data, reply: '已取消', proposal: null, attachments: null },
      delay,
    }
  }
  return { code: 0, message: 'OK', data, delay }
}

const aiChatCancelHandler: MockHandler = (config) => {
  const body = parseBody<AiChatCancelRequest>(config)
  const turnId = body?.turnId?.trim()
  if (!turnId) {
    return { httpStatus: 400, code: 40001, message: 'turnId 不能为空', delay: 100 }
  }
  cancelledMockTurns.add(turnId)
  traceMock({ kind: 'cancel', turnId })
  return { code: 0, message: 'OK', data: null, delay: 120 }
}

async function createMockBooking(): Promise<BookingCreatedVO | MockResult> {
  bookingSeq += 1
  const roomId = `400${((bookingSeq - 1) % 5) + 2}`
  const start = dayjs().tz(TZ).add(1, 'day').hour(19).minute(0).second(0)
  const handler = bookingMockHandlers['POST /bookings']
  const result = await handler(
    {
      data: {
        roomId,
        setMealId: '5001',
        startTime: start.format('YYYY-MM-DDTHH:mm:ss+08:00'),
      },
    } as Parameters<MockHandler>[0],
    {},
  )
  if ((result.httpStatus ?? 200) >= 400) {
    return result
  }
  return result.data as BookingCreatedVO
}

const aiConfirmHandler: MockHandler = async (config) => {
  const body = parseBody<{ confirmToken?: string }>(config)
  const token = body?.confirmToken
  if (!token) {
    return { httpStatus: 400, code: 40001, message: 'confirmToken 不能为空', delay: 150 }
  }
  if (flag('mockConfirmExpired') || consumedTokens.has(token)) {
    return { httpStatus: 409, code: 40903, message: '确认已过期或已处理，请重新询问', delay: 250 }
  }
  if (flag('mockConfirmConflict')) {
    return { httpStatus: 409, code: 40901, message: '预约时间区间冲突', delay: 300 }
  }
  consumedTokens.add(token)

  if (token.includes('cancel')) {
    return { code: 0, message: 'OK', data: null, delay: 400 }
  }

  const booking = await createMockBooking()
  if ('code' in booking) {
    return { ...booking, httpStatus: booking.httpStatus ?? 409, delay: 300 }
  }
  if (flag('mockAiAsync')) {
    pendingAiAsync.set(booking.bookingId, { polls: 0, booking })
    const accepted: BookingCreationAcceptedVO = {
      reservationId: booking.bookingId,
      status: 'PENDING',
    }
    return { httpStatus: 202, code: 0, message: 'OK', data: accepted, delay: 350 }
  }
  return { code: 0, message: 'OK', data: booking, delay: 350 }
}

const aiCreationStatusHandler: MockHandler = (config, pathParams) => {
  const reservationId = pathParams.reservationId ?? ''
  const entry = pendingAiAsync.get(reservationId)
  if (!entry) {
    const fallback = bookingMockHandlers['GET /bookings/:reservationId/creation-status']
    return fallback
      ? fallback(config, pathParams)
      : { code: 0, message: 'OK', data: { status: 'PENDING' }, delay: 120 }
  }
  if (entry.polls === 0) {
    entry.polls += 1
    const data: BookingCreationStatusVO = { status: 'PENDING' }
    return { code: 0, message: 'OK', data, delay: 120 }
  }
  pendingAiAsync.delete(reservationId)
  const data: BookingCreationStatusVO = { status: 'SUCCESS', booking: entry.booking }
  return { code: 0, message: 'OK', data, delay: 120 }
}

export const aiMockHandlers: Record<string, MockHandler> = {
  'POST /ai/chat': aiChatHandler,
  'POST /ai/chat/cancel': aiChatCancelHandler,
  'POST /ai/confirm': aiConfirmHandler,
  'GET /bookings/:reservationId/creation-status': aiCreationStatusHandler,
}
