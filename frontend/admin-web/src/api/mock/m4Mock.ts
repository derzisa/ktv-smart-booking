import { AxiosError } from 'axios'
import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from 'axios'

import type {
  BookingManageVO,
  DeviceEventVO,
  OrderManageVO,
  PaymentStatus
} from '@/types/bookingAdmin'
import type { ApiResponse, LoginUserVO, PageResult } from '@/types/api'

/**
 * M4 管理端接口临时 mock（后端 transaction-service 尚未实现）。
 * - 显式开关：VITE_M4_MOCK=true 时启用，页面会展示“演示数据 · 后端未就绪”标识；
 * - 形状严格按 docs/api/openapi.yaml v2.0.0；接口就绪后把开关置 false 并删除本文件；
 * - 走 axios adapter，因此 403/401 仍由 request.ts 的响应拦截器统一 toast。
 */
export const m4MockEnabled = import.meta.env.VITE_M4_MOCK === 'true'

const MOCK_DELAY_MS = 550

type BookingSeed = Omit<BookingManageVO, 'orderId' | 'customerId'>

const BOOKING_SEED: BookingSeed[] = [
  {
    bookingId: '1960000000000000012',
    bookingNo: 'BK20261124000012',
    orderNo: 'OD20261124000012',
    paymentStatus: 'PAID',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000101',
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: '1965000000000000001',
    setMealName: '2 小时欢唱套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: '2026-11-24T19:00:00+08:00',
    endTime: '2026-11-24T21:00:00+08:00',
    bookingStatus: 'CONFIRMED',
    expiresAt: null,
    createdAt: '2026-11-24T10:12:00+08:00'
  },
  {
    bookingId: '1960000000000000011',
    bookingNo: 'BK20261124000011',
    orderNo: 'OD20261124000011',
    paymentStatus: 'PENDING_PAYMENT',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000201',
    roomName: 'V201',
    roomTypeName: '中包',
    setMealId: '1965000000000000002',
    setMealName: '3 小时欢唱套餐',
    packagePrice: 7900,
    durationMinutes: 180,
    startTime: '2026-11-24T20:00:00+08:00',
    endTime: '2026-11-24T23:00:00+08:00',
    bookingStatus: 'PENDING_PAYMENT',
    expiresAt: '2026-11-24T20:15:00+08:00',
    createdAt: '2026-11-24T11:02:00+08:00'
  },
  {
    bookingId: '1960000000000000010',
    bookingNo: 'BK20261124000010',
    orderNo: 'OD20261124000010',
    paymentStatus: 'PAID',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000301',
    roomName: 'V301',
    roomTypeName: '大包',
    setMealId: '1965000000000000003',
    setMealName: '4 小时欢唱套餐',
    packagePrice: 9900,
    durationMinutes: 240,
    startTime: '2026-11-24T18:00:00+08:00',
    endTime: '2026-11-24T22:00:00+08:00',
    bookingStatus: 'IN_USE',
    expiresAt: null,
    createdAt: '2026-11-24T09:40:00+08:00'
  },
  {
    bookingId: '1960000000000000009',
    bookingNo: 'BK20261124000009',
    orderNo: 'OD20261124000009',
    paymentStatus: 'PAID',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000102',
    roomName: 'V102',
    roomTypeName: '小包',
    setMealId: '1965000000000000001',
    setMealName: '2 小时欢唱套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: '2026-11-24T14:00:00+08:00',
    endTime: '2026-11-24T16:00:00+08:00',
    bookingStatus: 'COMPLETED',
    expiresAt: null,
    createdAt: '2026-11-24T08:20:00+08:00'
  },
  {
    bookingId: '1960000000000000008',
    bookingNo: 'BK20261124000008',
    orderNo: 'OD20261124000008',
    paymentStatus: 'PAID',
    storeId: '2002',
    storeName: '示例·城西店',
    roomId: '1950000000000000401',
    roomName: 'A201',
    roomTypeName: '中包',
    setMealId: '1965000000000000002',
    setMealName: '3 小时欢唱套餐',
    packagePrice: 7900,
    durationMinutes: 180,
    startTime: '2026-11-24T21:00:00+08:00',
    endTime: '2026-11-25T00:00:00+08:00',
    bookingStatus: 'CONFIRMED',
    expiresAt: null,
    createdAt: '2026-11-23T21:05:00+08:00'
  },
  {
    bookingId: '1960000000000000007',
    bookingNo: 'BK20261123000007',
    orderNo: 'OD20261123000007',
    paymentStatus: 'PAID',
    storeId: '2002',
    storeName: '示例·城西店',
    roomId: '1950000000000000402',
    roomName: 'A101',
    roomTypeName: '小包',
    setMealId: '1965000000000000001',
    setMealName: '2 小时欢唱套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: '2026-11-23T19:00:00+08:00',
    endTime: '2026-11-23T21:00:00+08:00',
    bookingStatus: 'COMPLETED',
    expiresAt: null,
    createdAt: '2026-11-23T10:15:00+08:00'
  },
  {
    bookingId: '1960000000000000006',
    bookingNo: 'BK20261123000006',
    orderNo: 'OD20261123000006',
    paymentStatus: 'CLOSED',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000202',
    roomName: 'V202',
    roomTypeName: '中包',
    setMealId: '1965000000000000002',
    setMealName: '3 小时欢唱套餐',
    packagePrice: 7900,
    durationMinutes: 180,
    startTime: '2026-11-23T20:00:00+08:00',
    endTime: '2026-11-23T23:00:00+08:00',
    bookingStatus: 'CANCELLED',
    expiresAt: null,
    createdAt: '2026-11-23T09:12:00+08:00'
  },
  {
    bookingId: '1960000000000000005',
    bookingNo: 'BK20261123000005',
    orderNo: 'OD20261123000005',
    paymentStatus: 'CLOSED',
    storeId: '2002',
    storeName: '示例·城西店',
    roomId: '1950000000000000403',
    roomName: 'A301',
    roomTypeName: '大包',
    setMealId: '1965000000000000003',
    setMealName: '4 小时欢唱套餐',
    packagePrice: 9900,
    durationMinutes: 240,
    startTime: '2026-11-23T18:00:00+08:00',
    endTime: '2026-11-23T22:00:00+08:00',
    bookingStatus: 'EXPIRED',
    expiresAt: '2026-11-23T10:15:00+08:00',
    createdAt: '2026-11-23T09:30:00+08:00'
  },
  {
    bookingId: '1960000000000000004',
    bookingNo: 'BK20261122000004',
    orderNo: 'OD20261122000004',
    paymentStatus: 'PAID',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000103',
    roomName: 'V103',
    roomTypeName: '小包',
    setMealId: '1965000000000000001',
    setMealName: '2 小时欢唱套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: '2026-11-22T19:00:00+08:00',
    endTime: '2026-11-22T21:00:00+08:00',
    bookingStatus: 'COMPLETED',
    expiresAt: null,
    createdAt: '2026-11-22T11:08:00+08:00'
  },
  {
    bookingId: '1960000000000000003',
    bookingNo: 'BK20261122000003',
    orderNo: 'OD20261122000003',
    paymentStatus: 'PAID',
    storeId: '2002',
    storeName: '示例·城西店',
    roomId: '1950000000000000404',
    roomName: 'A202',
    roomTypeName: '中包',
    setMealId: '1965000000000000002',
    setMealName: '3 小时欢唱套餐',
    packagePrice: 7900,
    durationMinutes: 180,
    startTime: '2026-11-22T20:00:00+08:00',
    endTime: '2026-11-22T23:00:00+08:00',
    bookingStatus: 'COMPLETED',
    expiresAt: null,
    createdAt: '2026-11-22T09:45:00+08:00'
  },
  {
    bookingId: '1960000000000000002',
    bookingNo: 'BK20261122000002',
    orderNo: 'OD20261122000002',
    paymentStatus: 'CLOSED',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000302',
    roomName: 'V302',
    roomTypeName: '大包',
    setMealId: '1965000000000000003',
    setMealName: '4 小时欢唱套餐',
    packagePrice: 9900,
    durationMinutes: 240,
    startTime: '2026-11-22T15:00:00+08:00',
    endTime: '2026-11-22T19:00:00+08:00',
    bookingStatus: 'CANCELLED',
    expiresAt: null,
    createdAt: '2026-11-22T08:30:00+08:00'
  },
  {
    bookingId: '1960000000000000001',
    bookingNo: 'BK20261122000001',
    orderNo: 'OD20261122000001',
    paymentStatus: 'PAID',
    storeId: '2001',
    storeName: '示例·城东店',
    roomId: '1950000000000000101',
    roomName: 'V101',
    roomTypeName: '小包',
    setMealId: '1965000000000000001',
    setMealName: '2 小时欢唱套餐',
    packagePrice: 5900,
    durationMinutes: 120,
    startTime: '2026-11-22T10:00:00+08:00',
    endTime: '2026-11-22T12:00:00+08:00',
    bookingStatus: 'COMPLETED',
    expiresAt: null,
    createdAt: '2026-11-22T08:02:00+08:00'
  }
]

// v2.1.0：预约补 orderId / customerId（顾客手机号、昵称等 M4-08 资料接口再补）
const BOOKINGS: BookingManageVO[] = BOOKING_SEED.map((booking, index) => ({
  ...booking,
  orderId: booking.bookingId.replace('1960', '1970'),
  customerId: `19100000000000000${String(12 - index).padStart(2, '0')}`
}))

const ORDERS: OrderManageVO[] = BOOKINGS
  .filter((booking) => booking.orderNo)
  .slice(0, 10)
  .map((booking) => {
    const paid = booking.paymentStatus === 'PAID'
    return {
      orderId: booking.orderId ?? booking.bookingId.replace('1960', '1970'),
      orderNo: booking.orderNo as string,
      bookingId: booking.bookingId,
      bookingNo: booking.bookingNo,
      storeId: booking.storeId,
      storeName: booking.storeName,
      roomName: booking.roomName,
      setMealName: booking.setMealName,
      startTime: booking.startTime,
      endTime: booking.endTime,
      totalAmount: booking.packagePrice,
      payableAmount: booking.packagePrice,
      paidAmount: paid ? booking.packagePrice : 0,
      paymentStatus: booking.paymentStatus as PaymentStatus,
      paymentChannel: 'PLATFORM_MOCK' as const,
      expiresAt: booking.expiresAt ?? '2026-11-24T23:59:00+08:00',
      paidAt: paid ? booking.createdAt : null,
      createdAt: booking.createdAt
    }
  })

type DeviceEventSeed = Omit<DeviceEventVO, 'bookingNo' | 'roomName'>

const DEVICE_EVENT_SEED: DeviceEventSeed[] = [
  {
    id: '1980000000000000009',
    bookingId: '1960000000000000012',
    roomId: '1950000000000000101',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-24T18:58:32+08:00'
  },
  {
    id: '1980000000000000008',
    bookingId: '1960000000000000010',
    roomId: '1950000000000000301',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-24T17:58:05+08:00'
  },
  {
    id: '1980000000000000007',
    bookingId: '1960000000000000010',
    roomId: '1950000000000000301',
    eventType: 'OPEN_DOOR',
    eventStatus: 'FAILED',
    occurredAt: '2026-11-24T17:57:10+08:00'
  },
  {
    id: '1980000000000000006',
    bookingId: '1960000000000000009',
    roomId: '1950000000000000102',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-24T13:58:44+08:00'
  },
  {
    id: '1980000000000000005',
    bookingId: '1960000000000000008',
    roomId: '1950000000000000401',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-24T12:01:20+08:00'
  },
  {
    id: '1980000000000000004',
    bookingId: '1960000000000000007',
    roomId: '1950000000000000402',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-23T18:59:01+08:00'
  },
  {
    id: '1980000000000000003',
    bookingId: '1960000000000000004',
    roomId: '1950000000000000103',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-22T18:57:36+08:00'
  },
  {
    id: '1980000000000000002',
    bookingId: '1960000000000000003',
    roomId: '1950000000000000404',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-22T19:58:50+08:00'
  },
  {
    id: '1980000000000000001',
    bookingId: '1960000000000000001',
    roomId: '1950000000000000101',
    eventType: 'OPEN_DOOR',
    eventStatus: 'SUCCESS',
    occurredAt: '2026-11-22T09:58:20+08:00'
  }
]

// v2.1.0：开门事件补 bookingNo / roomName（由预约快照关联）
const DEVICE_EVENTS: DeviceEventVO[] = DEVICE_EVENT_SEED.map((event) => {
  const booking = BOOKINGS.find((item) => item.bookingId === event.bookingId)
  return {
    ...event,
    bookingNo: booking?.bookingNo ?? '',
    roomName: booking?.roomName ?? ''
  }
})

export function isM4MockUrl(url?: string): boolean {
  if (!url) {
    return false
  }
  return (
    url.includes('/bookings/manage') ||
    url.includes('/orders/manage') ||
    url.includes('/device-events')
  )
}

function ok<T>(data: T): ApiResponse<T> {
  return { code: 0, message: 'OK', data }
}

function forbidden(message: string): ApiResponse<null> {
  return { code: 40302, message, data: null }
}

function pageOf<T>(list: T[], params: Record<string, unknown>): PageResult<T> {
  const page = Math.max(1, Number(params.page ?? 1))
  const size = Math.min(100, Math.max(1, Number(params.size ?? 10)))
  return {
    records: list.slice((page - 1) * size, page * size),
    total: list.length,
    page,
    size
  }
}

let identityCache: { token: string; role: number; storeId: string } | null = null

/**
 * 不解码 JWT：storeId 在 JWT 中是 JSON number，19 位 ID 会被 JS 舍入。
 * 身份以 /api/staff/me 返回为准（登录响应/store 内同样来自接口）。
 */
async function resolveIdentity(
  config: InternalAxiosRequestConfig
): Promise<{ role: number; storeId: string }> {
  const raw =
    typeof config.headers?.get === 'function'
      ? config.headers.get('Authorization')
      : (config.headers as Record<string, unknown> | undefined)?.Authorization
  const token = String(raw ?? '').replace(/^Bearer\s+/i, '')
  if (!token) {
    return { role: 1, storeId: '' }
  }
  if (identityCache?.token === token) {
    return identityCache
  }
  try {
    const response = await fetch('/api/staff/me', {
      headers: { Authorization: `Bearer ${token}` }
    })
    const body = (await response.json()) as ApiResponse<LoginUserVO>
    if (body.code === 0 && body.data) {
      identityCache = {
        token,
        role: Number(body.data.role ?? 1),
        storeId: String(body.data.storeId ?? '')
      }
      return identityCache
    }
  } catch {
    // 接口不可用时按总部兜底，仅影响演示数据范围
  }
  return { role: 1, storeId: '' }
}

function respond<T>(
  config: InternalAxiosRequestConfig,
  status: number,
  body: ApiResponse<T>
): Promise<AxiosResponse<ApiResponse<T>>> {
  const response: AxiosResponse<ApiResponse<T>> = {
    data: body,
    status,
    statusText: String(status),
    headers: {},
    config,
    request: {}
  }
  if (status >= 200 && status < 300) {
    return Promise.resolve(response)
  }
  return Promise.reject(
    new AxiosError(
      body.message,
      status >= 500 ? AxiosError.ERR_BAD_RESPONSE : AxiosError.ERR_BAD_REQUEST,
      config,
      {},
      response
    )
  )
}

function bookingStoreId(bookingId: string): string {
  return BOOKINGS.find((booking) => booking.bookingId === bookingId)?.storeId ?? ''
}

/** 按 openapi v2.0.0 形状返回；role=2 强制本店，越权返回 40302 */
export const m4MockAdapter: AxiosAdapter = async (config) => {
  await new Promise((resolve) => setTimeout(resolve, MOCK_DELAY_MS))

  const request = config as InternalAxiosRequestConfig
  const params = (config.params ?? {}) as Record<string, unknown>
  const identity = await resolveIdentity(request)
  const scopedStoreId = identity.role === 2 ? identity.storeId : ''
  const url = config.url ?? ''

  if (url.includes('/bookings/manage')) {
    if (identity.role === 2 && params.storeId && String(params.storeId) !== scopedStoreId) {
      return respond(request, 403, forbidden('无权查看其他门店的预约记录'))
    }
    let list = BOOKINGS
    if (identity.role === 2) {
      list = list.filter((booking) => booking.storeId === scopedStoreId)
    } else if (params.storeId) {
      list = list.filter((booking) => booking.storeId === String(params.storeId))
    }
    if (params.status) {
      list = list.filter((booking) => booking.bookingStatus === params.status)
    }
    if (params.date) {
      list = list.filter((booking) => booking.startTime.slice(0, 10) === String(params.date))
    }
    list = [...list].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
    return respond(request, 200, ok(pageOf(list, params)))
  }

  if (url.includes('/orders/manage')) {
    if (identity.role === 2 && params.storeId && String(params.storeId) !== scopedStoreId) {
      return respond(request, 403, forbidden('无权查看其他门店的订单'))
    }
    let list = ORDERS
    if (identity.role === 2) {
      list = list.filter((order) => order.storeId === scopedStoreId)
    } else if (params.storeId) {
      list = list.filter((order) => order.storeId === String(params.storeId))
    }
    if (params.paymentStatus) {
      list = list.filter((order) => order.paymentStatus === params.paymentStatus)
    }
    list = [...list].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
    return respond(request, 200, ok(pageOf(list, params)))
  }

  if (url.includes('/device-events')) {
    if (identity.role === 2 && params.storeId && String(params.storeId) !== scopedStoreId) {
      return respond(request, 403, forbidden('无权查看其他门店的开门记录'))
    }
    let list = DEVICE_EVENTS
    if (identity.role === 2) {
      if (params.bookingId) {
        const storeId = bookingStoreId(String(params.bookingId))
        if (storeId && storeId !== scopedStoreId) {
          return respond(request, 403, forbidden('无权查看其他门店的开门记录'))
        }
      }
      list = list.filter((event) => bookingStoreId(event.bookingId) === scopedStoreId)
    } else if (params.storeId) {
      list = list.filter((event) => bookingStoreId(event.bookingId) === String(params.storeId))
    }
    if (params.bookingId) {
      list = list.filter((event) => event.bookingId === String(params.bookingId))
    }
    list = [...list].sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))
    return respond(request, 200, ok(list))
  }

  return respond(request, 404, {
    code: 40401,
    message: '资源不存在',
    data: null
  })
}
