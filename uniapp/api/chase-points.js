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

export const getReusableVouchers = (matchId, options = {}) => {
  return get('/api/chase-points/vouchers/reusable', { match_id: matchId }, options)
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
