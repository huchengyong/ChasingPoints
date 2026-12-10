import { defineStore } from 'pinia'
import { getVitalityStatus } from '@/api/vitality.js'
import { getChasePointsAccount } from '@/api/chase-points.js'

const normalizeIdentity = ({ userId = 0, authGeneration = -1 } = {}) => ({
  userId: Number(userId) || 0,
  authGeneration: Number(authGeneration)
})

const emptyState = () => ({
  vitalityStatus: null,
  chaseAccount: null
})

export const useVitalityChaseStore = defineStore('vitalityChase', {
  state: () => ({
    ownerUserId: 0,
    authGeneration: -1,
    loadingVitality: false,
    loadingChase: false,
    inFlightVitality: null,
    inFlightChase: null,
    ...emptyState()
  }),

  actions: {
    matchesIdentity(identity) {
      const n = normalizeIdentity(identity)
      return this.ownerUserId === n.userId && this.authGeneration === n.authGeneration
    },

    ensureIdentity(identity) {
      const n = normalizeIdentity(identity)
      if (n.userId <= 0) {
        this.clear()
        return false
      }
      if (!this.matchesIdentity(n)) {
        Object.assign(this, {
          ownerUserId: n.userId,
          authGeneration: n.authGeneration,
          loadingVitality: false,
          loadingChase: false,
          inFlightVitality: null,
          inFlightChase: null,
          ...emptyState()
        })
      }
      return true
    },

    async fetchVitality(identity, { silent = true } = {}) {
      if (!this.ensureIdentity(identity)) return null
      if (this.inFlightVitality) return this.inFlightVitality

      const expected = normalizeIdentity(identity)
      this.loadingVitality = true
      const req = getVitalityStatus({ silent }).then((res = {}) => {
        if (!this.matchesIdentity(expected) || this.inFlightVitality !== req) {
          return this.vitalityStatus
        }
        if (res.success) {
          this.vitalityStatus = res
        }
        return this.vitalityStatus
      }).finally(() => {
        if (this.inFlightVitality === req) {
          this.inFlightVitality = null
          this.loadingVitality = false
        }
      })

      this.inFlightVitality = req
      return req
    },

    async fetchChaseAccount(identity, { silent = true } = {}) {
      if (!this.ensureIdentity(identity)) return null
      if (this.inFlightChase) return this.inFlightChase

      const expected = normalizeIdentity(identity)
      this.loadingChase = true
      const req = getChasePointsAccount({ silent }).then((res = {}) => {
        if (!this.matchesIdentity(expected) || this.inFlightChase !== req) {
          return this.chaseAccount
        }
        if (res.success) {
          this.chaseAccount = res
        }
        return this.chaseAccount
      }).finally(() => {
        if (this.inFlightChase === req) {
          this.inFlightChase = null
          this.loadingChase = false
        }
      })

      this.inFlightChase = req
      return req
    },

    clear() {
      Object.assign(this, {
        ownerUserId: 0,
        authGeneration: -1,
        loadingVitality: false,
        loadingChase: false,
        inFlightVitality: null,
        inFlightChase: null,
        ...emptyState()
      })
    }
  }
})
