import { get, post } from '@/utils/request.js'

const writeChasePoints = (url, data = {}) => post(url, data).catch((error) => {
  if (error.statusCode >= 200 && error.statusCode < 300 && error.category === 'business' && error.responseData?.success === false) {
    return error.responseData
  }
  throw error
})

export const getChasePointsAccount = (options = {}) => {
  return get('/api/chase-points/account', {}, options)
}

export const getChasePointsLogs = (params = {}, options = {}) => {
  return get('/api/chase-points/logs', params, options)
}

export const getReusableVouchers = (matchId, params = {}, options = {}) => {
  const query = { match_id: matchId }
  if (Number(params?.venue_id) > 0) query.venue_id = Number(params.venue_id)
  const venueName = String(params?.venue_name || '').trim()
  if (venueName) query.venue_name = venueName
  return get('/api/chase-points/vouchers/reusable', query, options)
}

export const submitChaseVoucher = (data = {}) => {
  return writeChasePoints('/api/chase-points/vouchers', data)
}

export const getChaseRedeemTiers = (options = {}) => {
  return get('/api/chase-points/redeem/tiers', {}, options)
}

export const redeemChasePoints = (data = {}) => {
  return writeChasePoints('/api/chase-points/redeem', data)
}

export const getChaseRedemptions = (params = {}, options = {}) => {
  return get('/api/chase-points/redemptions', params, options)
}

export default {
  getChasePointsAccount,
  getChasePointsLogs,
  getReusableVouchers,
  submitChaseVoucher,
  getChaseRedeemTiers,
  redeemChasePoints,
  getChaseRedemptions
}
