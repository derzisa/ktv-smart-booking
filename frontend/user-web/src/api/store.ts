import { request } from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  BrowseRoomVO,
  PackageVO,
  RoomStatus,
  RoomTypeVO,
  RoomVO,
  StoreStatus,
  StoreVO,
} from '@/types/store'

/**
 * 浏览域只读接口（docs/api/openapi.yaml 第 1 批，全部匿名可访问）
 * baseURL 已是 /api，这里只写资源路径（AGENTS §5.1 全链路路径一致）
 */

export interface StoreListQuery {
  page?: number
  size?: number
  city?: string
  status?: StoreStatus
  /**
   * 门店名/地址模糊搜索。
   * ⚠ 该参数**尚未进入契约**（openapi v1.4.0 的 /api/stores 只有 page/size/city/status），
   * 属 user-web-spec §6-1 待后端增量的需求；后端未实现前只有 mock 生效，传了也会被忽略。
   */
  keyword?: string
}

/** GET /api/stores —— 门店列表（分页） */
export function listStores(params: StoreListQuery = {}): Promise<PageResult<StoreVO>> {
  return request.get<PageResult<StoreVO>>('/stores', { params })
}

/** GET /api/stores/{id} —— 门店详情，不存在时后端回 404 / code 40401 */
export function getStore(id: string): Promise<StoreVO> {
  return request.get<StoreVO>(`/stores/${id}`)
}

export interface RoomListQuery {
  storeId: string
  roomTypeId?: string
  status?: RoomStatus
  capacityMin?: number
  page?: number
  size?: number
}

/** GET /api/rooms —— 包厢列表（按门店，分页） */
export function listRooms(params: RoomListQuery): Promise<PageResult<RoomVO>> {
  return request.get<PageResult<RoomVO>>('/rooms', { params })
}

export interface BrowseRoomQuery {
  storeId: string
  roomTypeId?: string
  capacityMin?: number
  page?: number
  size?: number
}

/** GET /api/stores/{storeId}/rooms/browse —— 包厢 + 房型 + 在售套餐（用户端聚合） */
export function browseStoreRooms(params: BrowseRoomQuery): Promise<PageResult<BrowseRoomVO>> {
  const { storeId, ...rest } = params
  return request.get<PageResult<BrowseRoomVO>>(`/stores/${storeId}/rooms/browse`, {
    params: rest,
  })
}

/** GET /api/rooms/{id}/browse —— 单包厢浏览详情（含适用在售套餐） */
export function browseRoomDetail(id: string): Promise<BrowseRoomVO> {
  return request.get<BrowseRoomVO>(`/rooms/${id}/browse`)
}

/**
 * GET /api/room-types —— 包厢类型列表
 * v2.1.0 起为全局资源（不再按 storeId），只支持 name 模糊筛选
 */
export function listRoomTypes(name?: string): Promise<RoomTypeVO[]> {
  return request.get<RoomTypeVO[]>('/room-types', { params: name ? { name } : {} })
}

export interface PackageListQuery {
  name?: string
  status?: 'ON_SALE' | 'OFF_SALE'
}

/**
 * GET /api/packages —— 套餐列表
 * v2.1.0 起为全局资源（不再按 storeId/roomTypeId），支持 name/status 筛选；
 * 适用房型用返回体里的 roomTypeIds 在前端过滤
 */
export function listPackages(params: PackageListQuery = {}): Promise<PackageVO[]> {
  return request.get<PackageVO[]>('/packages', { params })
}
