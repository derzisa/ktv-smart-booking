import type { PageResult } from '@/types/api'
import type {
  BrowseRoomVO,
  PackageVO,
  RoomTypeVO,
  RoomVO,
  StoreRegionVO,
  StoreVO,
} from '@/types/store'
import { getMockScenario, type MockHandler, type MockPathParams, type MockResult } from './scenario'

/**
 * 浏览域 mock 数据（字段严格按 docs/api/openapi.yaml v1.4.0）
 * 全部为占位内容，不含真实地址/电话（红线 R-07）。
 */

const STORES: StoreVO[] = [
  {
    id: '2001',
    name: '示例 KTV · 示例一店',
    city: '长沙市',
    province: '湖南省',
    district: '芙蓉区',
    address: '示例路 1 号示例广场 5 层 5031-5035 铺',
    status: 'OPEN',
    longitude: 112.98,
    latitude: 28.19,
    // 与 booking.mock 的非营业时段（每天 02:00–10:00）保持一致
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0001',
  },
  {
    id: '2002',
    name: '示例 KTV · 示例二店',
    city: '长沙市',
    province: '湖南省',
    district: '岳麓区',
    address: '示例大道 88 号示例商业街 2 层',
    status: 'OPEN',
    longitude: 112.9,
    latitude: 28.17,
    openTime: '13:00',
    closeTime: '01:00',
    contactNumber: '000-0000-0002',
  },
  {
    id: '2003',
    name: '示例 KTV · 示例三店',
    city: '长沙市',
    province: '湖南省',
    district: '长沙县',
    address: '示例中路 6 号 5 层',
    status: 'OPEN',
    longitude: 113.08,
    latitude: 28.24,
    openTime: '12:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0003',
  },
  {
    id: '2004',
    name: '示例 KTV · 示例四店',
    city: '长沙市',
    province: '湖南省',
    district: '岳麓区',
    address: '示例湖路 18 号 3 层',
    status: 'CLOSED',
    longitude: 112.88,
    latitude: 28.19,
    openTime: '14:00',
    closeTime: '00:00',
    contactNumber: '000-0000-0004',
  },
  {
    id: '2005',
    name: '示例 KTV · 城南二店',
    city: '株洲市',
    province: '湖南省',
    district: '天元区',
    address: '示例湘江路 20 号示例广场 4 层',
    status: 'OPEN',
    longitude: 113.12,
    latitude: 27.83,
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0005',
  },
  {
    id: '2006',
    name: '示例 KTV · 城北三店',
    city: '株洲市',
    province: '湖南省',
    district: '石峰区',
    address: '示例建设路 66 号示例中心 3 层',
    status: 'OPEN',
    // 故意不给经纬度：用于验证距离排序时无坐标门店排后且不显示距离
    openTime: '11:00',
    closeTime: '03:00',
    contactNumber: '000-0000-0006',
  },
  {
    id: '2007',
    name: '示例 KTV · 五江店',
    city: '长沙市',
    province: '湖南省',
    district: '岳麓区',
    address: '示例滨江路 99 号示例大厦 2 层',
    status: 'OPEN',
    longitude: 112.95,
    latitude: 28.21,
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0007',
  },
  {
    id: '2008',
    name: '示例 KTV · 六岭店',
    city: '长沙市',
    province: '湖南省',
    district: '芙蓉区',
    address: '示例解放路 128 号示例商厦 6 层',
    status: 'OPEN',
    longitude: 113.01,
    latitude: 28.2,
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0008',
  },
  {
    id: '2009',
    name: '示例 KTV · 桂南示例店',
    city: '南宁市',
    province: '广西壮族自治区',
    district: '青秀区',
    address: '示例民族大道 1 号示例广场 2 层',
    status: 'OPEN',
    longitude: 108.33,
    latitude: 22.82,
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0009',
  },
  {
    id: '2010',
    name: '示例 KTV · 桂北示例店',
    city: '桂林市',
    province: '广西壮族自治区',
    district: '七星区',
    address: '示例漓江路 8 号示例中心 3 层',
    status: 'OPEN',
    longitude: 110.30,
    latitude: 25.27,
    openTime: '10:00',
    closeTime: '02:00',
    contactNumber: '000-0000-0010',
  },
]

/** 包厢类型全局（storeId 返回 null） */
const ROOM_TYPES: RoomTypeVO[] = [
  { id: '3001', storeId: null, name: '特惠小包', minCapacity: 3, maxCapacity: 5 },
  { id: '3002', storeId: null, name: '小包', minCapacity: 3, maxCapacity: 5 },
  { id: '3003', storeId: null, name: '中包', minCapacity: 4, maxCapacity: 7 },
  { id: '3004', storeId: null, name: '大包', minCapacity: 8, maxCapacity: 12 },
]

const ROOMS: RoomVO[] = [
  { id: '4001', storeId: '2001', roomTypeId: '3001', name: '201', capacity: 5, status: 'ENABLED', roomTypeName: '特惠小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4002', storeId: '2001', roomTypeId: '3001', name: '202', capacity: 5, status: 'ENABLED', roomTypeName: '特惠小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4003', storeId: '2001', roomTypeId: '3002', name: '301', capacity: 5, status: 'ENABLED', roomTypeName: '小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4004', storeId: '2001', roomTypeId: '3002', name: '302', capacity: 5, status: 'MAINTENANCE', roomTypeName: '小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4005', storeId: '2001', roomTypeId: '3003', name: '501', capacity: 7, status: 'ENABLED', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
  { id: '4006', storeId: '2001', roomTypeId: '3003', name: '502', capacity: 7, status: 'ENABLED', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
  { id: '4007', storeId: '2001', roomTypeId: '3004', name: '601', capacity: 12, status: 'ENABLED', roomTypeName: '大包', minCapacity: 8, maxCapacity: 12 },
  { id: '4008', storeId: '2001', roomTypeId: '3004', name: '602', capacity: 12, status: 'DISABLED', roomTypeName: '大包', minCapacity: 8, maxCapacity: 12 },
  { id: '4101', storeId: '2002', roomTypeId: '3001', name: '101', capacity: 5, status: 'ENABLED', roomTypeName: '特惠小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4102', storeId: '2002', roomTypeId: '3002', name: '102', capacity: 5, status: 'ENABLED', roomTypeName: '小包', minCapacity: 3, maxCapacity: 5 },
  { id: '4103', storeId: '2002', roomTypeId: '3003', name: '201', capacity: 7, status: 'ENABLED', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
  { id: '4201', storeId: '2003', roomTypeId: '3003', name: 'A01', capacity: 7, status: 'ENABLED', roomTypeName: '中包', minCapacity: 4, maxCapacity: 7 },
  { id: '4202', storeId: '2003', roomTypeId: '3004', name: 'B01', capacity: 12, status: 'ENABLED', roomTypeName: '大包', minCapacity: 8, maxCapacity: 12 },
]

/** 套餐全局（storeId 返回 null）；roomTypeIds/status 按契约 v1.5.1 补齐 */
const PACKAGES: PackageVO[] = [
  { id: '5001', storeId: null, name: '2 小时套餐', priceAmount: 5900, durationMinutes: 120, status: 'ON_SALE', roomTypeIds: ['3001', '3002', '3003'] },
  { id: '5002', storeId: null, name: '3 小时套餐', priceAmount: 7900, durationMinutes: 180, status: 'ON_SALE', roomTypeIds: ['3001', '3002', '3003'] },
  { id: '5003', storeId: null, name: '4 小时套餐', priceAmount: 9900, durationMinutes: 240, status: 'ON_SALE', roomTypeIds: ['3003', '3004'] },
]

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

function paginate<T>(items: T[], params: Record<string, unknown>): PageResult<T> {
  const rawPage = Number(params.page ?? 1)
  const rawSize = Number(params.size ?? 10)
  const page = Number.isFinite(rawPage) && rawPage >= 1 ? Math.floor(rawPage) : 1
  const size = Number.isFinite(rawSize) && rawSize >= 1 ? Math.min(Math.floor(rawSize), 100) : 10
  const start = (page - 1) * size
  return { records: items.slice(start, start + size), total: items.length, page, size }
}

/** 统一的三态开关：error 返回 500/50001；empty 由各 handler 自己剪成空集合 */
function failIfError(): MockResult | null {
  if (getMockScenario() === 'error') {
    return { httpStatus: 500, code: 50001, message: '模拟故障：门店服务暂时不可用', delay: 600 }
  }
  return null
}

const listStores: MockHandler = (config) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const params = readParams(config)
  const province = readString(params, 'province')
  const city = readString(params, 'city')
  const district = readString(params, 'district')
  const status = readString(params, 'status')
  const keyword = readString(params, 'keyword').trim().toLowerCase()

  let rows = STORES
  if (province) {
    rows = rows.filter((store) => store.province === province)
  }
  if (city) {
    rows = rows.filter((store) => store.city === city)
  }
  if (district) {
    rows = rows.filter((store) => store.district === district)
  }
  if (status) {
    rows = rows.filter((store) => store.status === status)
  }
  if (keyword) {
    rows = rows.filter(
      (store) =>
        store.city.toLowerCase().includes(keyword) ||
        store.name.toLowerCase().includes(keyword) ||
        store.address.toLowerCase().includes(keyword),
    )
  }

  const data: PageResult<StoreVO> =
    getMockScenario() === 'empty'
      ? { records: [], total: 0, page: 1, size: 10 }
      : paginate(rows, params)

  return { code: 0, message: 'OK', data, delay: 450 }
}

/** openapi v4.5.1：从门店表按 status 过滤后聚合去重 province/city/district，按省/市/区升序 */
const listStoreRegions: MockHandler = (config) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }
  const status = readString(readParams(config), 'status')
  const seen = new Map<string, StoreRegionVO>()
  for (const store of STORES) {
    if (status && store.status !== status) {
      continue
    }
    const province = store.province ?? ''
    const city = store.city ?? ''
    const district = store.district ?? ''
    if (!province || !city || !district) {
      continue
    }
    const key = `${province}\u0000${city}\u0000${district}`
    if (!seen.has(key)) {
      seen.set(key, { province, city, district })
    }
  }
  const data = getMockScenario() === 'empty' ? [] : Array.from(seen.values())
  data.sort((a, b) => a.province.localeCompare(b.province, 'zh-CN') || a.city.localeCompare(b.city, 'zh-CN') || a.district.localeCompare(b.district, 'zh-CN'))
  return { code: 0, message: 'OK', data, delay: 250 }
}

const getStore: MockHandler = (_config, pathParams: MockPathParams) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const store = STORES.find((item) => item.id === pathParams.id)
  if (!store) {
    return { httpStatus: 404, code: 40401, message: '门店不存在', delay: 300 }
  }
  return { code: 0, message: 'OK', data: store, delay: 400 }
}

const listRooms: MockHandler = (config) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const params = readParams(config)
  const storeId = readString(params, 'storeId')
  if (!storeId) {
    return { httpStatus: 400, code: 40001, message: 'storeId 不能为空', delay: 200 }
  }

  const roomTypeId = readString(params, 'roomTypeId')
  const status = readString(params, 'status')
  const capacityMin = Number(params.capacityMin ?? 0)

  let rows = ROOMS.filter((room) => room.storeId === storeId)
  if (roomTypeId) {
    rows = rows.filter((room) => room.roomTypeId === roomTypeId)
  }
  if (status) {
    rows = rows.filter((room) => room.status === status)
  }
  if (Number.isFinite(capacityMin) && capacityMin > 0) {
    rows = rows.filter((room) => room.capacity >= capacityMin)
  }

  const data: PageResult<RoomVO> =
    getMockScenario() === 'empty'
      ? { records: [], total: 0, page: 1, size: 10 }
      : paginate(rows, params)

  return { code: 0, message: 'OK', data, delay: 450 }
}

/** 把管理端 RoomVO 补成用户端 BrowseRoomVO：套餐按房型过滤且在售 */
function toBrowseRoom(room: RoomVO): BrowseRoomVO {
  return {
    ...room,
    setMeals: PACKAGES.filter(
      (item) =>
        item.status === 'ON_SALE' &&
        (!item.roomTypeIds || item.roomTypeIds.includes(room.roomTypeId)),
    ),
  }
}

const browseStoreRooms: MockHandler = (config, pathParams: MockPathParams) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const params = readParams(config)
  const storeId = pathParams.storeId ?? ''
  if (!storeId) {
    return { httpStatus: 400, code: 40001, message: 'storeId 不能为空', delay: 200 }
  }

  const roomTypeId = readString(params, 'roomTypeId')
  const capacityMin = Number(params.capacityMin ?? 0)
  let rows = ROOMS.filter((room) => room.storeId === storeId && room.status === 'ENABLED')
  if (roomTypeId) {
    rows = rows.filter((room) => room.roomTypeId === roomTypeId)
  }
  if (Number.isFinite(capacityMin) && capacityMin > 0) {
    rows = rows.filter((room) => room.capacity >= capacityMin)
  }

  const data: PageResult<BrowseRoomVO> =
    getMockScenario() === 'empty'
      ? { records: [], total: 0, page: 1, size: 10 }
      : paginate(rows.map(toBrowseRoom), params)
  return { code: 0, message: 'OK', data, delay: 450 }
}

const browseRoomDetail: MockHandler = (_config, pathParams: MockPathParams) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const room = ROOMS.find((item) => item.id === pathParams.id && item.status === 'ENABLED')
  if (!room) {
    return { httpStatus: 404, code: 40401, message: '包厢不存在', delay: 300 }
  }
  return { code: 0, message: 'OK', data: toBrowseRoom(room), delay: 350 }
}

/** v2.1.0：包厢类型为全局资源，只支持 name 模糊筛选 */
const listRoomTypes: MockHandler = (config) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const name = readString(readParams(config), 'name').trim()
  let rows = ROOM_TYPES
  if (name) {
    rows = rows.filter((item) => item.name.includes(name))
  }
  if (getMockScenario() === 'empty') {
    rows = []
  }
  return { code: 0, message: 'OK', data: rows, delay: 300 }
}

/** v2.1.0：套餐为全局资源，支持 name/status 筛选 */
const listPackages: MockHandler = (config) => {
  const failed = failIfError()
  if (failed) {
    return failed
  }

  const params = readParams(config)
  const name = readString(params, 'name').trim()
  const status = readString(params, 'status')

  let rows = PACKAGES
  if (name) {
    rows = rows.filter((item) => item.name.includes(name))
  }
  if (status) {
    rows = rows.filter((item) => item.status === status)
  }
  if (getMockScenario() === 'empty') {
    rows = []
  }
  return { code: 0, message: 'OK', data: rows, delay: 450 }
}

export const storeMockHandlers: Record<string, MockHandler> = {
  'GET /stores': listStores,
  // 注意：静态路由 /stores/regions 必须排在 /stores/:id 之前，防止被 :id 通配吞掉
  'GET /stores/regions': listStoreRegions,
  'GET /stores/:id': getStore,
  'GET /rooms': listRooms,
  'GET /stores/:storeId/rooms/browse': browseStoreRooms,
  'GET /rooms/:id/browse': browseRoomDetail,
  'GET /room-types': listRoomTypes,
  'GET /packages': listPackages,
}
