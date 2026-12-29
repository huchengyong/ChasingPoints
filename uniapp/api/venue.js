/**
 * 球馆模块 API 接口
 */
import { get, post } from '@/utils/request.js'

/**
 * 获取球馆列表
 * @param {Object} params { page, page_size, city, latitude, longitude, sort_by }
 */
export const getVenueList = (params) => {
  return get('/api/venue/list', params)
}

/**
 * 获取球馆详情
 * @param {Object} params { venue_id, latitude, longitude }
 */
export const getVenueDetail = (params) => {
  return get('/api/venue/detail', params)
}

/**
 * 获取附近球馆
 * @param {Object} params { latitude, longitude, radius, limit }
 */
export const getNearbyVenues = (params) => {
  return get('/api/venue/nearby', params)
}

/**
 * 获取地区选项
 * @param {Object} params { parent_id }
 */
export const getVenueAreaOptions = (params) => {
  return get('/api/venue/areas', params)
}

/**
 * 按坐标解析省市区（需登录）
 * @param {Object} params { latitude, longitude }
 */
export const getVenueRegionByLocation = (params, options = {}) => {
  return get('/api/venue/reverse-region', params, options)
}

/**
 * 创建/上传球馆
 * @param {Object} data { name, address, city, district, latitude, longitude, on_site }，on_site 表示坐标是用户在店内提交时的位置（GCJ-02）
 */
export const createVenue = (data) => {
  return post('/api/venue/create', data)
}

/**
 * 球馆签到
 * @param {Object} data { venue_id, latitude, longitude }，坐标为 GCJ-02 精确位置，传入时由后端核对是否到店
 */
export const checkinVenue = (data) => {
  return post('/api/venue/checkin', data)
}
