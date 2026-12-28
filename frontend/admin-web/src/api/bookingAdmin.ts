import type {
  BookingManageQuery,
  BookingPage,
  DeviceEventQuery,
  DeviceEventVO,
  OrderManageQuery,
  OrderPage
} from '@/types/bookingAdmin'
import { get } from '@/utils/request'

/** 管理端预约分页（openapi v2.0.0：GET /api/bookings/manage） */
export function getManageBookings(params: BookingManageQuery = {}): Promise<BookingPage> {
  return get<BookingPage>('/bookings/manage', { ...params })
}

/** 管理端订单分页（openapi v2.0.0：GET /api/orders/manage） */
export function getManageOrders(params: OrderManageQuery = {}): Promise<OrderPage> {
  return get<OrderPage>('/orders/manage', { ...params })
}

/** 开门事件查询（openapi v2.0.0：GET /api/device-events，返回数组） */
export function getDeviceEvents(params: DeviceEventQuery = {}): Promise<DeviceEventVO[]> {
  return get<DeviceEventVO[]>('/device-events', { ...params })
}
