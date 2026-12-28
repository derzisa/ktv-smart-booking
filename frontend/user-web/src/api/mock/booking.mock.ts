import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import type { PageResult } from '@/types/api'
import type {
  BlockedIntervalVO,
  BookingCreationAcceptedVO,
  BookingCreationStatusVO,
  BookingCreatedVO,
  BookingCreateDTO,
  BookingStatus,
  BookingStatusCountVO,
  BookingVO,
  OrderVO,
  PaymentResultVO,
  RoomRealtimeDetailVO,
  RoomRealtimeVO,
} from '@/types/booking'
import type { MockHandler } from './scenario'

dayjs.extend(utc)
dayjs.extend(timezone)
dayjs.tz.setDefault('Asia/Shanghai')

/**
 * 交易域 mock（严格按 openapi v2.0.0 的形状）
 *
 * 只在 `VITE_USE_MOCK_BOOKING=true` 时挂载：transaction-service 未部署期间使用。
 * 请求层做分流——只拦 /bookings、/orders，其余请求放行给真实后端（见 api/mock/index.ts）。
 * 服务就绪后把开关置 false，页面代码零改动。
 */

const PAY_WINDOW_MINUTES = 15
const TZ = 'Asia/Shanghai'
const DEMO_STORE_ID = '2001'
const DEMO_STORE_NAME = '示例 KTV · 示例广场店'

const now = (): dayjs.Dayjs => dayjs().tz(TZ)
const iso = (value: dayjs.Dayjs): string => value.format('YYYY-MM-DDTHH:mm:ss+08:00')

interface MockRecord {
  booking: BookingVO
  order: OrderVO
}

const db: MockRecord[] = []

/** 预置一条已支付预约，让"我的预约"不至于只有空态 */
function seed(): void {
  const start = now().add(1, 'day').hour(19).minute(30).second(0).millisecond(0)
  const created = now().subtract(2, 'hour')
  const booking: BookingVO = {
    bookingId: '700000000000000001',
    bookingNo: 'BK202611240001',
    orderId: '800000000000000001',
    orderNo: 'OD202611240001',
    paymentStatus: 'PAID',
    storeId: DEMO_STORE_ID,
    storeName: DEMO_STORE_NAME,
    roomId: 'rm-mock-101',
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: '920000000000000001',
    setMealName: '2小时套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: iso(start),
    endTime: iso(start.add(120, 'minute')),
    bookingStatus: 'CONFIRMED',
    expiresAt: null,
    createdAt: iso(created),
  }
  const order: OrderVO = {
    orderId: '800000000000000001',
    orderNo: 'OD202611240001',
    bookingId: booking.bookingId,
    bookingNo: booking.bookingNo,
    storeId: booking.storeId,
    storeName: booking.storeName,
    roomName: booking.roomName,
    setMealName: booking.setMealName,
    startTime: booking.startTime,
    endTime: booking.endTime,
    totalAmount: 5900,
    payableAmount: 5900,
    paidAmount: 5900,
    paymentStatus: 'PAID',
    paymentChannel: 'PLATFORM_MOCK',
    expiresAt: iso(created.add(PAY_WINDOW_MINUTES, 'minute')),
    paidAt: iso(created.add(3, 'minute')),
    createdAt: iso(created),
  }
  db.push({ booking, order })

  // 第二天 00:00-02:00 再压一条（深夜场），用来演示：
  // 时间轴左端是 00:00，而推荐起点要跳过这段预订与非营业时段，落在 10:00
  const earlyStart = now().add(1, 'day').hour(0).minute(0).second(0).millisecond(0)
  const earlyBooking: BookingVO = {
    bookingId: '700000000000000002',
    bookingNo: 'BK202611240002',
    orderId: '800000000000000002',
    orderNo: 'OD202611240002',
    paymentStatus: 'PAID',
    storeId: DEMO_STORE_ID,
    storeName: DEMO_STORE_NAME,
    roomId: 'rm-mock-101',
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: '920000000000000001',
    setMealName: '2小时套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: iso(earlyStart),
    endTime: iso(earlyStart.add(120, 'minute')),
    bookingStatus: 'CONFIRMED',
    expiresAt: null,
    createdAt: iso(created),
  }
  const earlyOrder: OrderVO = {
    ...order,
    orderId: '800000000000000002',
    orderNo: 'OD202611240002',
    bookingId: earlyBooking.bookingId,
    bookingNo: earlyBooking.bookingNo,
    startTime: earlyBooking.startTime,
    endTime: earlyBooking.endTime,
  }
  db.push({ booking: earlyBooking, order: earlyOrder })

  // 再压一条「待支付」，让预约列表的"去支付"（BookingVO.orderId）与订单列表的"支付"都有对象
  const pendingStart = now().add(1, 'day').hour(15).minute(0).second(0).millisecond(0)
  const pendingAt = now().subtract(3, 'minute')
  const pendingBooking: BookingVO = {
    bookingId: '700000000000000003',
    bookingNo: 'BK202611240003',
    orderId: '800000000000000003',
    orderNo: 'OD202611240003',
    paymentStatus: 'PENDING_PAYMENT',
    storeId: DEMO_STORE_ID,
    storeName: DEMO_STORE_NAME,
    roomId: 'rm-mock-101',
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: '920000000000000001',
    setMealName: '2小时套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: iso(pendingStart),
    endTime: iso(pendingStart.add(120, 'minute')),
    bookingStatus: 'PENDING_PAYMENT',
    expiresAt: iso(pendingAt.add(PAY_WINDOW_MINUTES, 'minute')),
    createdAt: iso(pendingAt),
  }
  const pendingOrder: OrderVO = {
    orderId: '800000000000000003',
    orderNo: 'OD202611240003',
    bookingId: pendingBooking.bookingId,
    bookingNo: pendingBooking.bookingNo,
    storeId: DEMO_STORE_ID,
    storeName: DEMO_STORE_NAME,
    roomName: 'V101',
    setMealName: pendingBooking.setMealName,
    startTime: pendingBooking.startTime,
    endTime: pendingBooking.endTime,
    totalAmount: 5900,
    payableAmount: 5900,
    paidAmount: 0,
    paymentStatus: 'PENDING_PAYMENT',
    paymentChannel: 'PLATFORM_MOCK',
    expiresAt: iso(pendingAt.add(PAY_WINDOW_MINUTES, 'minute')),
    paidAt: null,
    createdAt: iso(pendingAt),
  }
  db.push({ booking: pendingBooking, order: pendingOrder })

  // 一条已超时（EXPIRED）：用来验证它被归入「已取消」tab，而不是单开一个 tab
  const expiredAt = now().subtract(1, 'day')
  const expiredBooking: BookingVO = {
    ...pendingBooking,
    bookingId: '700000000000000004',
    bookingNo: 'BK202611230004',
    orderId: '800000000000000004',
    orderNo: 'OD202611230004',
    bookingStatus: 'EXPIRED',
    paymentStatus: 'CLOSED',
    startTime: iso(expiredAt.hour(15).minute(0).second(0)),
    endTime: iso(expiredAt.hour(17).minute(0).second(0)),
    expiresAt: iso(expiredAt.add(PAY_WINDOW_MINUTES, 'minute')),
    createdAt: iso(expiredAt.subtract(20, 'minute')),
  }
  db.push({
    booking: expiredBooking,
    order: {
      ...pendingOrder,
      orderId: '800000000000000004',
      orderNo: 'OD202611230004',
      bookingId: expiredBooking.bookingId,
      bookingNo: expiredBooking.bookingNo,
      paymentStatus: 'CLOSED',
      startTime: expiredBooking.startTime,
      endTime: expiredBooking.endTime,
      expiresAt: expiredBooking.expiresAt ?? '',
      createdAt: expiredBooking.createdAt,
    },
  })

  // 非整点预订：14:43–15:43 —— 前端按原始区间相交渲染，14:30 与 15:30 两格都会亮
  const oddStart = now().add(1, 'day').hour(14).minute(43).second(0).millisecond(0)
  db.push({
    booking: {
      ...pendingBooking,
      bookingId: '700000000000000005',
      bookingNo: 'BK202611240005',
      orderId: '800000000000000005',
      orderNo: 'OD202611240005',
      roomId: '4001',
      roomName: '201',
      roomTypeName: '特惠小包',
      startTime: iso(oddStart),
      endTime: iso(oddStart.add(60, 'minute')),
      bookingStatus: 'CONFIRMED',
      paymentStatus: 'PAID',
      expiresAt: null,
    },
    order: {
      ...pendingOrder,
      orderId: '800000000000000005',
      orderNo: 'OD202611240005',
      bookingId: '700000000000000005',
      bookingNo: 'BK202611240005',
      roomName: '201',
      startTime: iso(oddStart),
      endTime: iso(oddStart.add(60, 'minute')),
      paymentStatus: 'PAID',
      paidAmount: 5900,
    },
  })

  // 全量 mock 模式下的门店 2001 / 包厢 4001 也压同样两条，保证离线截图与真联调一致
  db.push({
    booking: {
      ...earlyBooking,
      bookingId: '700000000000000011',
      bookingNo: 'BK202611240011',
      orderId: '800000000000000011',
      orderNo: 'OD202611240011',
      roomId: '4001',
      roomName: '201',
      roomTypeName: '特惠小包',
    },
    order: {
      ...earlyOrder,
      orderId: '800000000000000011',
      orderNo: 'OD202611240011',
      bookingId: '700000000000000011',
      bookingNo: 'BK202611240011',
      roomName: '201',
    },
  })
  db.push({
    booking: {
      ...booking,
      bookingId: '700000000000000012',
      bookingNo: 'BK202611240012',
      orderId: '800000000000000012',
      orderNo: 'OD202611240012',
      roomId: '4001',
      roomName: '201',
      roomTypeName: '特惠小包',
    },
    order: {
      ...order,
      orderId: '800000000000000012',
      orderNo: 'OD202611240012',
      bookingId: '700000000000000012',
      bookingNo: 'BK202611240012',
      roomName: '201',
    },
  })
}
seed()

function readParams(config: { params?: unknown }): Record<string, unknown> {
  return (config.params ?? {}) as Record<string, unknown>
}

function readString(params: Record<string, unknown>, key: string): string {
  const value = params[key]
  if (typeof value === 'string') {
    return value
  }
  if (value === null || value === undefined) {
    return ''
  }
  return String(value)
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

function paginate<T>(items: T[], params: Record<string, unknown>): PageResult<T> {
  const rawPage = Number(params.page ?? 1)
  const rawSize = Number(params.size ?? 10)
  const page = Number.isFinite(rawPage) && rawPage >= 1 ? Math.floor(rawPage) : 1
  const size = Number.isFinite(rawSize) && rawSize >= 1 ? Math.min(Math.floor(rawSize), 50) : 10
  const start = (page - 1) * size
  return { records: items.slice(start, start + size), total: items.length, page, size }
}

function clipToWindow(
  startIso: string,
  endIso: string,
  windowStart: dayjs.Dayjs,
  windowEnd: dayjs.Dayjs,
): BlockedIntervalVO | null {
  const start = dayjs(startIso).tz(TZ)
  const end = dayjs(endIso).tz(TZ)
  const from = start.isAfter(windowStart) ? start : windowStart
  const to = end.isBefore(windowEnd) ? end : windowEnd
  if (!to.isAfter(from)) {
    return null
  }
  return { startTime: iso(from), endTime: iso(to), reason: 'OCCUPIED' }
}

/**
 * 展示窗口（v2.1.1）：48 个 30 分钟格子
 * 今天 = 当前半小时整点起 24 小时；未来 = 当日 00:00 起 24 小时。
 */
function displayWindow(date: string): { start: dayjs.Dayjs; end: dayjs.Dayjs } {
  const day = dayjs.tz(date, 'YYYY-MM-DD', TZ)
  const start =
    date === now().format('YYYY-MM-DD')
      ? now().minute(now().minute() < 30 ? 0 : 30).second(0).millisecond(0)
      : day.hour(0).minute(0).second(0).millisecond(0)
  return { start, end: start.add(24, 'hour') }
}

/** 演示门店营业时间 10:00 - 次日 02:00，即每天 02:00–10:00 非营业 */
const OPEN_HOUR = 10
const CLOSE_HOUR = 2

function closedFor(windowStart: dayjs.Dayjs, windowEnd: dayjs.Dayjs): BlockedIntervalVO[] {
  const result: BlockedIntervalVO[] = []
  let day = windowStart.startOf('day')
  while (day.isBefore(windowEnd)) {
    const clipped = clipToWindow(
      iso(day.hour(CLOSE_HOUR).minute(0).second(0)),
      iso(day.hour(OPEN_HOUR).minute(0).second(0)),
      windowStart,
      windowEnd,
    )
    if (clipped) {
      result.push({ ...clipped, reason: 'CLOSED' })
    }
    day = day.add(1, 'day')
  }
  return result
}

function blockedFor(
  roomId: string,
  windowStart: dayjs.Dayjs,
  windowEnd: dayjs.Dayjs,
): BlockedIntervalVO[] {
  const occupied = db
    .filter((item) => item.booking.roomId === roomId)
    .filter((item) =>
      ['PENDING_PAYMENT', 'CONFIRMED', 'IN_USE'].includes(item.booking.bookingStatus),
    )
    .map((item) => clipToWindow(item.booking.startTime, item.booking.endTime, windowStart, windowEnd))
    .filter((item): item is BlockedIntervalVO => item !== null)

  return [...occupied, ...closedFor(windowStart, windowEnd)].sort((a, b) =>
    a.startTime.localeCompare(b.startTime),
  )
}

function suggestStart(
  windowStart: dayjs.Dayjs,
  windowEnd: dayjs.Dayjs,
  blocked: BlockedIntervalVO[],
  duration: number,
): string | null {
  let cursor = windowStart
  for (const item of [...blocked].sort((a, b) => a.startTime.localeCompare(b.startTime))) {
    const blockStart = dayjs(item.startTime).tz(TZ)
    if (!cursor.add(duration, 'minute').isAfter(blockStart)) {
      return iso(cursor)
    }
    const blockEnd = dayjs(item.endTime).tz(TZ)
    if (blockEnd.isAfter(cursor)) {
      cursor = blockEnd
    }
  }
  return cursor.add(duration, 'minute').isAfter(windowEnd) ? null : iso(cursor)
}

function overlaps(start: dayjs.Dayjs, end: dayjs.Dayjs, blocked: BlockedIntervalVO[]): boolean {
  return blocked.some((item) => {
    const blockStart = dayjs(item.startTime).tz(TZ)
    const blockEnd = dayjs(item.endTime).tz(TZ)
    return start.isBefore(blockEnd) && end.isAfter(blockStart)
  })
}

/* ---------------- handlers ---------------- */

/** 演示门店的包厢清单（与 store.mock 的 2001 门店启用房一致） */
const DEMO_ROOM_IDS = ['4001', '4002', '4003', '4005', '4006', '4007']

/** 列表页房态：沿用旧列表房态语义（BOOKED 取下一场开始时间） */
function currentStatusForList(roomId: string): RoomRealtimeVO['currentStatus'] {
  const current = now()
  const active = db.filter(
    (item) =>
      item.booking.roomId === roomId &&
      ['PENDING_PAYMENT', 'CONFIRMED', 'IN_USE'].includes(item.booking.bookingStatus),
  )
  const inUse = active.find(
    (item) =>
      current.isAfter(dayjs(item.booking.startTime).tz(TZ)) &&
      current.isBefore(dayjs(item.booking.endTime).tz(TZ)),
  )
  if (inUse) {
    return { status: 'IN_USE', endsAt: inUse.booking.endTime }
  }
  const upcoming = active
    .filter((item) => dayjs(item.booking.startTime).tz(TZ).isAfter(current))
    .sort((a, b) => a.booking.startTime.localeCompare(b.booking.startTime))[0]
  if (upcoming) {
    return { status: 'BOOKED', endsAt: upcoming.booking.startTime }
  }
  return { status: 'FREE', endsAt: null }
}

/** 详情页房态：沿用旧详情房态语义（BOOKED 取阻塞段结束时间） */
function currentStatusForDetail(
  roomId: string,
  blocked: BlockedIntervalVO[],
): RoomRealtimeVO['currentStatus'] {
  const current = now()
  const inUse = db.find(
    (item) =>
      item.booking.roomId === roomId &&
      item.booking.bookingStatus === 'IN_USE' &&
      current.isAfter(dayjs(item.booking.startTime).tz(TZ)) &&
      current.isBefore(dayjs(item.booking.endTime).tz(TZ)),
  )
  return {
    status: inUse ? 'IN_USE' : blocked.length > 0 ? 'BOOKED' : 'FREE',
    endsAt: inUse ? inUse.booking.endTime : (blocked[0]?.endTime ?? null),
  }
}

const listRoomRealtime: MockHandler = (config) => {
  const params = readParams(config)
  const storeId = readString(params, 'storeId')
  const date = readString(params, 'date')
  if (!storeId || !date) {
    return { httpStatus: 400, code: 40001, message: 'storeId/date 不能为空', delay: 150 }
  }

  const { start, end } = displayWindow(date)
  const data: RoomRealtimeVO[] = DEMO_ROOM_IDS.map((roomId) => ({
    roomId,
    displayStart: iso(start),
    displayEnd: iso(end),
    blockedIntervals: blockedFor(roomId, start, end),
    currentStatus: currentStatusForList(roomId),
  }))
  return { code: 0, message: 'OK', data, delay: 260 }
}

const getRoomRealtimeDetail: MockHandler = (config, pathParams) => {
  const params = readParams(config)
  const roomId = pathParams.roomId
  const date = readString(params, 'date')
  const duration = Number(params.durationMinutes)

  if (!roomId || !date) {
    return { httpStatus: 400, code: 40001, message: 'roomId/date 不能为空', delay: 150 }
  }
  if (!Number.isFinite(duration) || duration < 1) {
    return { httpStatus: 400, code: 40001, message: 'durationMinutes 必须大于 0', delay: 150 }
  }

  const { start, end } = displayWindow(date)
  const blocked = blockedFor(roomId, start, end)
  const data: RoomRealtimeDetailVO = {
    roomId,
    date,
    displayStart: iso(start),
    displayEnd: iso(end),
    blockedIntervals: blocked,
    currentStatus: currentStatusForDetail(roomId, blocked),
    suggestedStartTime: suggestStart(start, end, blocked, duration),
  }
  return { code: 0, message: 'OK', data, delay: 260 }
}

/** 202 异步受理的 mock 状态：mockAsync=1 成功 / mockAsyncFail=1 40901 / mockAsyncTimeout=1 永不终态 */
interface PendingAsyncCreation {
  mode: 'success' | 'fail' | 'timeout'
  polls: number
  booking: BookingCreatedVO
}

const pendingAsyncCreations = new Map<string, PendingAsyncCreation>()

function asyncMockMode(): PendingAsyncCreation['mode'] | null {
  if (typeof window === 'undefined') {
    return null
  }
  const search = window.location.search
  if (search.includes('mockAsyncFail=1')) {
    return 'fail'
  }
  if (search.includes('mockAsyncTimeout=1')) {
    return 'timeout'
  }
  return search.includes('mockAsync=1') ? 'success' : null
}

const createBookingHandler: MockHandler = (config) => {
  const body = parseBody<BookingCreateDTO>(config)
  if (!body || !body.roomId || !body.setMealId || !body.startTime) {
    return {
      httpStatus: 400,
      code: 40001,
      message: '参数校验失败：roomId/setMealId/startTime 必填',
      delay: 200,
    }
  }

  const start = dayjs(body.startTime).tz(TZ)
  if (!start.isValid()) {
    return { httpStatus: 400, code: 40001, message: 'startTime 格式不正确', delay: 200 }
  }

  const duration = body.setMealId.endsWith('002') ? 180 : body.setMealId.endsWith('003') ? 240 : 120
  const end = start.add(duration, 'minute')
  const { start: windowStart, end: windowEnd } = displayWindow(start.format('YYYY-MM-DD'))

  const blocked = blockedFor(body.roomId, windowStart, windowEnd)
  const closed = blocked.filter((item) => item.reason === 'CLOSED')
  const occupied = blocked.filter((item) => item.reason === 'OCCUPIED')

  // 40905：不在营业时间 / 跨非营业时段 / 超出时间轴窗口
  if (start.isBefore(windowStart) || end.isAfter(windowEnd) || overlaps(start, end, closed)) {
    return { httpStatus: 409, code: 40905, message: '不在营业时间或跨越非营业时段', delay: 300 }
  }

  // 40901：与已有预订重叠
  if (overlaps(start, end, occupied)) {
    return { httpStatus: 409, code: 40901, message: '预约时间区间冲突', delay: 300 }
  }

  // 演示用：`?mockConflict=1` 时强制返回 40901，用来截图"时段刚被订走"的冲突态
  if (typeof window !== 'undefined' && window.location.search.includes('mockConflict=1')) {
    return { httpStatus: 409, code: 40901, message: '预约时间区间冲突', delay: 300 }
  }

  const created = now()
  const expiresAt = created.add(PAY_WINDOW_MINUTES, 'minute')
  const seq = String(db.length + 1).padStart(4, '0')
  const bookingId = `700000000000${seq}`
  const orderId = `800000000000${seq}`

  const booking: BookingVO = {
    bookingId,
    bookingNo: `BK${created.format('YYYYMMDD')}${seq}`,
    orderId,
    orderNo: `OD${created.format('YYYYMMDD')}${seq}`,
    paymentStatus: 'PENDING_PAYMENT',
    storeId: DEMO_STORE_ID,
    storeName: DEMO_STORE_NAME,
    roomId: body.roomId,
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: body.setMealId,
    setMealName: `${duration / 60}小时套餐`,
    packagePrice: duration === 120 ? 5900 : duration === 180 ? 7900 : 9900,
    durationMinutes: duration,
    startTime: iso(start),
    endTime: iso(end),
    bookingStatus: 'PENDING_PAYMENT',
    expiresAt: iso(expiresAt),
    createdAt: iso(created),
  }
  const order: OrderVO = {
    orderId,
    orderNo: booking.orderNo ?? '',
    bookingId,
    bookingNo: booking.bookingNo,
    storeId: booking.storeId,
    storeName: booking.storeName,
    roomName: booking.roomName,
    setMealName: booking.setMealName,
    startTime: booking.startTime,
    endTime: booking.endTime,
    totalAmount: booking.packagePrice,
    payableAmount: booking.packagePrice,
    paidAmount: 0,
    paymentStatus: 'PENDING_PAYMENT',
    paymentChannel: 'PLATFORM_MOCK',
    expiresAt: iso(expiresAt),
    paidAt: null,
    createdAt: iso(created),
  }
  db.push({ booking, order })

  const data: BookingCreatedVO = {
    bookingId,
    bookingNo: booking.bookingNo,
    orderId,
    orderNo: order.orderNo,
    bookingStatus: 'PENDING_PAYMENT',
    paymentStatus: 'PENDING_PAYMENT',
    startTime: booking.startTime,
    endTime: booking.endTime,
    expiresAt: iso(expiresAt),
    payableAmount: booking.packagePrice,
  }
  const asyncMode = asyncMockMode()
  if (asyncMode) {
    pendingAsyncCreations.set(bookingId, { mode: asyncMode, polls: 0, booking: data })
    const accepted: BookingCreationAcceptedVO = { reservationId: bookingId, status: 'PENDING' }
    return { httpStatus: 202, code: 0, message: 'OK', data: accepted, delay: 420 }
  }
  return { code: 0, message: 'OK', data, delay: 420 }
}

/** V4 异步创建状态：首次 PENDING（success/fail 模式先吊一次），之后按模式给终态 */
const getBookingCreationStatusHandler: MockHandler = (_config, pathParams) => {
  const reservationId = pathParams.reservationId ?? ''
  const entry = pendingAsyncCreations.get(reservationId)
  if (!entry) {
    const data: BookingCreationStatusVO = { status: 'PENDING' }
    return { code: 0, message: 'OK', data, delay: 120 }
  }
  if (entry.mode === 'timeout') {
    const data: BookingCreationStatusVO = { status: 'PENDING' }
    return { code: 0, message: 'OK', data, delay: 120 }
  }
  if (entry.polls === 0) {
    entry.polls += 1
    const data: BookingCreationStatusVO = { status: 'PENDING' }
    return { code: 0, message: 'OK', data, delay: 120 }
  }
  pendingAsyncCreations.delete(reservationId)
  if (entry.mode === 'fail') {
    const data: BookingCreationStatusVO = {
      status: 'FAILED',
      code: 40901,
      message: '预约时间区间冲突',
    }
    return { code: 0, message: 'OK', data, delay: 120 }
  }
  const data: BookingCreationStatusVO = { status: 'SUCCESS', booking: entry.booking }
  return { code: 0, message: 'OK', data, delay: 120 }
}

const getBookingStatusCounts: MockHandler = () => {
  const data: BookingStatusCountVO = {
    pendingPayment: 0,
    confirmed: 0,
    inUse: 0,
    completed: 0,
    cancelled: 0,
    expired: 0,
  }
  db.forEach(({ booking }) => {
    switch (booking.bookingStatus) {
      case 'PENDING_PAYMENT':
        data.pendingPayment += 1
        break
      case 'CONFIRMED':
        data.confirmed += 1
        break
      case 'IN_USE':
        data.inUse += 1
        break
      case 'COMPLETED':
        data.completed += 1
        break
      case 'CANCELLED':
        data.cancelled += 1
        break
      case 'EXPIRED':
        data.expired += 1
        break
    }
  })
  return { code: 0, message: 'OK', data, delay: 200 }
}

const pageMyBookings: MockHandler = (config) => {
  const params = readParams(config)
  const status = readString(params, 'status') as BookingStatus | ''
  let rows = db.map((item) => item.booking)
  if (status) {
    rows = rows.filter((item) => item.bookingStatus === status)
  }
  rows = [...rows].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  return { code: 0, message: 'OK', data: paginate(rows, params), delay: 300 }
}

const getMyBooking: MockHandler = (_config, pathParams) => {
  const found = db.find((item) => item.booking.bookingId === pathParams.id)
  if (!found) {
    return { httpStatus: 404, code: 40401, message: '预约不存在', delay: 200 }
  }
  return { code: 0, message: 'OK', data: found.booking, delay: 220 }
}

const cancelBookingHandler: MockHandler = (_config, pathParams) => {
  const found = db.find((item) => item.booking.bookingId === pathParams.id)
  if (!found) {
    return { httpStatus: 404, code: 40401, message: '预约不存在', delay: 200 }
  }
  if (!['PENDING_PAYMENT', 'CONFIRMED'].includes(found.booking.bookingStatus)) {
    return { httpStatus: 409, code: 40902, message: '当前状态不可取消', delay: 200 }
  }
  const wasPaid = found.order.paymentStatus === 'PAID'
  found.booking.bookingStatus = 'CANCELLED'
  found.booking.paymentStatus = wasPaid ? 'REFUNDED' : 'CLOSED'
  found.order.paymentStatus = wasPaid ? 'REFUNDED' : 'CLOSED'
  return { code: 0, message: 'OK', data: null, delay: 320 }
}

const pageMyOrders: MockHandler = (config) => {
  const params = readParams(config)
  const paymentStatus = readString(params, 'paymentStatus')
  let rows = db.map((item) => item.order)
  if (paymentStatus) {
    rows = rows.filter((item) => item.paymentStatus === paymentStatus)
  }
  rows = [...rows].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  return { code: 0, message: 'OK', data: paginate(rows, params), delay: 300 }
}

const getMyOrder: MockHandler = (_config, pathParams) => {
  const found = db.find((item) => item.order.orderId === pathParams.id)
  if (!found) {
    return { httpStatus: 404, code: 40401, message: '订单不存在', delay: 200 }
  }
  return { code: 0, message: 'OK', data: found.order, delay: 220 }
}

const payOrderHandler: MockHandler = (_config, pathParams) => {
  const found = db.find((item) => item.order.orderId === pathParams.id)
  if (!found) {
    return { httpStatus: 404, code: 40401, message: '订单不存在', delay: 200 }
  }

  if (found.order.paymentStatus === 'PAID') {
    const paid: PaymentResultVO = {
      orderId: found.order.orderId,
      orderNo: found.order.orderNo,
      paymentStatus: 'PAID',
      paidAmount: found.order.paidAmount,
      paidAt: found.order.paidAt,
    }
    return { code: 0, message: 'OK', data: paid, delay: 150 }
  }
  if (found.order.paymentStatus !== 'PENDING_PAYMENT') {
    return { httpStatus: 409, code: 40902, message: '订单状态不可支付', delay: 200 }
  }
  if (now().isAfter(dayjs(found.order.expiresAt).tz(TZ))) {
    found.order.paymentStatus = 'CLOSED'
    found.booking.bookingStatus = 'EXPIRED'
    return { httpStatus: 409, code: 40902, message: '订单已超时关闭', delay: 200 }
  }

  const paidAt = now()
  found.order.paymentStatus = 'PAID'
  found.order.paidAmount = found.order.payableAmount
  found.order.paidAt = iso(paidAt)
  found.booking.bookingStatus = 'CONFIRMED'
  found.booking.paymentStatus = 'PAID'

  const data: PaymentResultVO = {
    orderId: found.order.orderId,
    orderNo: found.order.orderNo,
    paymentStatus: 'PAID',
    paidAmount: found.order.paidAmount,
    paidAt: found.order.paidAt,
  }
  return { code: 0, message: 'OK', data, delay: 520 }
}

export const bookingMockHandlers: Record<string, MockHandler> = {
  'GET /bookings/room-realtime': listRoomRealtime,
  'GET /bookings/room-realtime/:roomId': getRoomRealtimeDetail,
  'GET /bookings/:reservationId/creation-status': getBookingCreationStatusHandler,
  'POST /bookings': createBookingHandler,
  'GET /bookings': pageMyBookings,
  'GET /bookings/status-counts': getBookingStatusCounts,
  'GET /bookings/:id': getMyBooking,
  'POST /bookings/:id/cancel': cancelBookingHandler,
  'GET /orders': pageMyOrders,
  'GET /orders/:id': getMyOrder,
  'POST /orders/:id/pay': payOrderHandler,
}
