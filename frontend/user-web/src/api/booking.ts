import { request } from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  BookingCreatedVO,
  BookingCreateDTO,
  BookingStatus,
  BookingStatusCountVO,
  BookingVO,
  OrderVO,
  PaymentResultVO,
  PaymentStatus,
  RoomRealtimeDetailVO,
  RoomRealtimeVO,
} from '@/types/booking'

/**
 * 预约交易接口（openapi v4.6.0：预约创建同步 200 返回 BookingCreatedVO）
 * 归属 transaction-service；后端未部署时由 VITE_USE_MOCK_BOOKING 提供同形 mock。
 */

/** GET /api/bookings/room-realtime —— 门店全部包厢的实时房态与当日时间轴 */
export function listRoomRealtime(storeId: string, date: string): Promise<RoomRealtimeVO[]> {
  return request.get<RoomRealtimeVO[]>('/bookings/room-realtime', {
    params: { storeId, date },
  })
}

export interface RoomRealtimeDetailQuery {
  roomId: string
  /** yyyy-MM-dd */
  date: string
  durationMinutes: number
}

/** GET /api/bookings/room-realtime/{roomId} —— 单包厢实时房态、时间轴与建议开始时间 */
export function getRoomRealtimeDetail(
  params: RoomRealtimeDetailQuery,
): Promise<RoomRealtimeDetailVO> {
  return request.get<RoomRealtimeDetailVO>(
    `/bookings/room-realtime/${params.roomId}`,
    { params: { date: params.date, durationMinutes: params.durationMinutes } },
  )
}

/** POST /api/bookings —— 同步创建预约 + 待支付订单（仅 200 BookingCreatedVO） */
export function createBooking(payload: BookingCreateDTO): Promise<BookingCreatedVO> {
  return request.post<BookingCreatedVO>('/bookings', payload)
}

export interface MyBookingQuery {
  page?: number
  size?: number
  status?: BookingStatus
}

/** GET /api/bookings —— 我的预约分页 */
export function pageMyBookings(
  params: MyBookingQuery = {},
  options: { silent?: boolean } = {},
): Promise<PageResult<BookingVO>> {
  return request.get<PageResult<BookingVO>>('/bookings', { params, silent: options.silent })
}

/** GET /api/bookings/status-counts —— 我的预约按状态统计（失败静默，由页面降级） */
export function getBookingStatusCounts(): Promise<BookingStatusCountVO> {
  return request.get<BookingStatusCountVO>('/bookings/status-counts', { silent: true })
}

/** GET /api/bookings/{id} —— 我的预约详情 */
export function getMyBooking(id: string): Promise<BookingVO> {
  return request.get<BookingVO>(`/bookings/${id}`)
}

/** POST /api/bookings/{id}/cancel —— 取消预约（待支付或已确认） */
export function cancelBooking(id: string): Promise<null> {
  return request.post<null>(`/bookings/${id}/cancel`)
}

export interface MyOrderQuery {
  page?: number
  size?: number
  paymentStatus?: PaymentStatus
}

/** GET /api/orders —— 我的订单分页 */
export function pageMyOrders(params: MyOrderQuery = {}): Promise<PageResult<OrderVO>> {
  return request.get<PageResult<OrderVO>>('/orders', { params })
}

/** GET /api/orders/{id} —— 我的订单详情 */
export function getMyOrder(id: string): Promise<OrderVO> {
  return request.get<OrderVO>(`/orders/${id}`)
}

/** POST /api/orders/{id}/pay —— 模拟支付（金额以服务端为准） */
export function payOrder(id: string): Promise<PaymentResultVO> {
  return request.post<PaymentResultVO>(`/orders/${id}/pay`)
}
