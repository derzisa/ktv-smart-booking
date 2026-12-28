/**
 * 浏览域模型 —— 逐字段对齐 `docs/api/openapi.yaml` v1.4.0（第 1 批）
 * 禁止在此之外臆造字段；契约变更走 docs/api/CHANGELOG.md。
 *
 * 注：openapi 中 VO 未标 `required`，前端按"后端必给"处理，展示层对空值做兜底。
 */

/** 门店营业状态 */
export type StoreStatus = 'OPEN' | 'CLOSED'

export interface StoreVO {
  /** Long → string（AGENTS §5.7） */
  id: string
  name: string
  city: string
  address: string
  status: StoreStatus
  province?: string
  district?: string
  longitude?: number
  latitude?: number
  /** 营业开始 HH:mm；后端实际返回 HH:mm:ss，展示前用 formatHm 归一 */
  openTime?: string
  /** 营业结束 HH:mm；小于 openTime 表示至次日 */
  closeTime?: string
  contactNumber?: string
  /** 后端实际返回但契约未列，仅作字段容错（1=已归档） */
  isArchive?: number
}

/** GET /api/stores/regions —— 门店表实时聚合的省/市/区县去重项（openapi v4.5.0） */
export interface StoreRegionVO {
  province: string
  city: string
  district: string
}

/** 包厢状态：ENABLED 可用 / DISABLED 停用 / MAINTENANCE 维护中 */
export type RoomStatus = 'ENABLED' | 'DISABLED' | 'MAINTENANCE'

export interface RoomVO {
  id: string
  storeId: string
  roomTypeId: string
  name: string
  /** 可容纳人数（取 max_capacity） */
  capacity: number
  status: RoomStatus
  /** 包厢类型名（join room_type） */
  roomTypeName?: string
  minCapacity?: number
  maxCapacity?: number
}

/** GET /api/stores/{storeId}/rooms/browse 与 /api/rooms/{id}/browse */
export interface BrowseRoomVO {
  id: string
  storeId: string
  roomTypeId: string
  name: string
  capacity: number
  status: RoomStatus
  roomTypeName?: string
  minCapacity?: number
  maxCapacity?: number
  /** 该包厢类型适用且在售的套餐 */
  setMeals: PackageVO[]
}

export interface RoomTypeVO {
  id: string
  /** 包厢类型全局，返回 null */
  storeId: string | null
  name: string
  minCapacity: number
  maxCapacity: number
}

export interface PackageVO {
  id: string
  /** 套餐全局，返回 null */
  storeId: string | null
  name: string
  /** 整数分（AGENTS §5.6） */
  priceAmount: number
  /** 套餐时长（分钟）；与价格的关系 D-06 未决，本页只做展示 */
  durationMinutes: number
  /** 上架状态（契约 v1.5.1）；前端只展示 ON_SALE */
  status?: 'ON_SALE' | 'OFF_SALE'
  /** 适用包厢类型（契约 v1.5.1） */
  roomTypeIds?: string[]
}
