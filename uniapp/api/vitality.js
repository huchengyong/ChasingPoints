import { get, post } from '@/utils/request.js'

const writeVitality = (url, data = {}) => post(url, data).catch((error) => {
  if (error.statusCode >= 200 && error.statusCode < 300 && error.category === 'business' && error.responseData?.success === false) {
    return error.responseData
  }
  throw error
})

export const getVitalityStatus = (options = {}) => {
  return get('/api/vitality/status', {}, options)
}

export const useReviveCard = (data = {}) => {
  return writeVitality('/api/vitality/revive', data)
}

export const claimMemberReviveCard = () => {
  return writeVitality('/api/vitality/claim-member-card', {})
}

export const dailyCheckin = () => {
  return writeVitality('/api/vitality/checkin', {})
}

export const getVitalityLogs = (params = {}, options = {}) => {
  return get('/api/vitality/logs', params, options)
}

export default {
  getVitalityStatus,
  useReviveCard,
  claimMemberReviveCard,
  dailyCheckin,
  getVitalityLogs
}
