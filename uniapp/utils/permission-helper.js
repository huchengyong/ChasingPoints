const CAMERA_SCOPE = 'scope.camera'
// 微信不允许同时声明 getFuzzyLocation 与 getLocation；到店签到需要精确位置，因此全部定位统一用 getLocation。
const LOCATION_SCOPE = 'scope.userLocation'

export const isLocationAuthorized = (authSetting) => authSetting?.[LOCATION_SCOPE] === true

const isAppLocationDenied = (uniApi) => (
  uniApi?.getAppAuthorizeSetting?.()?.locationAuthorized === 'denied'
)

const hasPermissionDenied = (error) => {
  const message = String(error?.errMsg || error?.message || '')
  return /denied|deny|refuse|forbidden|auth/i.test(message)
}

export const classifyScanFailure = (error) => {
  const message = String(error?.errMsg || error?.message || '').toLowerCase()
  if (/cancel|取消/.test(message)) return 'cancelled'
  if (hasPermissionDenied(error)) return 'permission-denied'
  return 'scan-failed'
}

export const showPermissionGuide = ({
  permissionLabel = '',
  action = '',
  uniApi = globalThis.uni
} = {}) => {
  return new Promise((resolve) => {
    if (!uniApi || typeof uniApi.showModal !== 'function') {
      return resolve(false)
    }

    uniApi.showModal({
      title: '需要权限',
      content: `${permissionLabel}未开启，无法${action}，请到设置中打开后重试。`,
      confirmText: '去设置',
      cancelText: '知道了',
      success: ({ confirm }) => {
        if (!confirm) {
          return resolve(false)
        }

        if (typeof uniApi.openSetting === 'function') {
          uniApi.openSetting({
            success: () => resolve(true),
            fail: () => resolve(false)
          })
          return
        }

        if (typeof uniApi.openAppAuthorizeSetting === 'function') {
          uniApi.openAppAuthorizeSetting({
            success: () => resolve(true),
            fail: () => resolve(false)
          })
          return
        }

        return resolve(false)
      },
      fail: () => resolve(false)
    })
  })
}

const parsePermissionError = (error) => {
  if (hasPermissionDenied(error)) {
    return {
      granted: false,
      reason: 'denied',
      message: '未授予对应权限'
    }
  }

  return {
    granted: false,
    reason: 'error',
    message: String(error?.errMsg || error?.message || '权限校验失败')
  }
}

export const requestPermission = async ({
  scope,
  permissionLabel,
  action,
  uniApi = globalThis.uni
} = {}) => {
  if (!uniApi) {
    return {
      granted: true,
      reason: 'unsupported-platform'
    }
  }

  if (typeof uniApi.authorize !== 'function') {
    return {
      granted: true,
      reason: 'unsupported-platform'
    }
  }

  const checkedFromSetting = await new Promise((resolve) => {
    if (typeof uniApi.getSetting !== 'function') {
      return resolve({ unknown: true })
    }

    uniApi.getSetting({
      success: ({ authSetting = {} }) => {
        if (authSetting?.[scope] === true) {
          resolve({ granted: true })
          return
        }

        if (authSetting?.[scope] === false) {
          // 此前已拒绝，系统不会再弹授权框，由调用方决定是否引导去设置。
          resolve({ granted: false, reason: 'denied', alreadyDenied: true, message: `${permissionLabel}已被拒绝` })
          return
        }

        resolve({ unknown: true })
      },
      fail: () => resolve({ unknown: true })
    })
  })

  if (checkedFromSetting.granted || checkedFromSetting.reason === 'denied') {
    return checkedFromSetting
  }

  return new Promise((resolve) => {
    uniApi.authorize({
      scope,
      success: () => resolve({ granted: true }),
      fail: (error) => resolve(parsePermissionError(error))
    })
  }).then((result) => {
    if (result.granted) return result

    if (result.reason === 'denied') {
      return showPermissionGuide({
        permissionLabel: permissionLabel || '权限',
        action: action || '继续',
        uniApi
      }).then(() => result)
    }

    if (typeof uniApi.showToast === 'function') {
      uniApi.showToast({
        title: result.message,
        icon: 'none'
      })
    }

    return result
  })
}

export const requestCameraPermission = ({ uniApi = globalThis.uni } = {}) => requestPermission({
  scope: CAMERA_SCOPE,
  permissionLabel: '相机权限',
  action: '扫码发起对局',
  uniApi
})

export const requestLocationPermission = ({ uniApi = globalThis.uni } = {}) => requestPermission({
  scope: LOCATION_SCOPE,
  permissionLabel: '位置信息权限',
  action: '查看附近球房',
  uniApi
})

export const scanQrCode = async ({
  onSuccess,
  onFailure,
  uniApi = globalThis.uni
} = {}) => {
  const permission = await requestCameraPermission({ uniApi })
  if (!permission.granted) {
    return {
      success: false,
      reason: permission.reason === 'denied' ? 'permission-denied' : 'permission-error',
      permission
    }
  }

  if (!uniApi || typeof uniApi.scanCode !== 'function') {
    if (typeof uniApi?.showToast === 'function') {
      uniApi.showToast({
        title: '当前端暂不支持扫码',
        icon: 'none'
      })
    }
    return {
      success: false,
      reason: 'unsupported'
    }
  }

  return new Promise((resolve) => {
    uniApi.scanCode({
      scanType: ['qrCode'],
      success: (res) => {
        onSuccess?.(res)
        resolve({ success: true, result: res })
      },
      fail: (error) => {
        onFailure?.(error)
        resolve({
          success: false,
          reason: classifyScanFailure(error),
          message: error?.errMsg || '扫码失败'
        })
      }
    })
  })
}

export const getCurrentLocation = async ({
  onPermissionDenied,
  uniApi = globalThis.uni,
  action = '查看附近球房',
  highAccuracy = false
} = {}) => {
  if (typeof uniApi?.getLocation !== 'function') {
    return { success: false, message: '当前端暂不支持定位' }
  }

  const permission = await requestPermission({
    scope: LOCATION_SCOPE,
    permissionLabel: '位置信息权限',
    action,
    uniApi
  })

  if (!permission.granted) {
    onPermissionDenied?.(permission)
    return { success: false, permission }
  }

  return new Promise((resolve) => {
    uniApi.getLocation({
      type: 'gcj02',
      // 微信要求超时时间不低于 3000 毫秒，高精度定位才生效。
      ...(highAccuracy ? { isHighAccuracy: true, highAccuracyExpireTime: 4000 } : {}),
      success: (res) => resolve({
        success: true,
        location: { latitude: res.latitude, longitude: res.longitude },
        accuracy: Number(res.accuracy) || 0
      }),
      fail: (error) => {
        if (hasPermissionDenied(error) || isAppLocationDenied(uniApi)) {
          resolve({
            success: false,
            message: error?.errMsg || '未授予位置信息权限',
            permission: { granted: false, reason: 'denied', alreadyDenied: true }
          })
          return
        }
        resolve({
          success: false,
          message: error?.errMsg || '定位获取失败',
          permission
        })
      }
    })
  })
}

// 签到和到店添加球馆共用：取当前精确位置；取不到时返回 null，并已向用户说明原因。
export const locateOnSite = async ({ action = '', uniApi = globalThis.uni } = {}) => {
  const result = await getCurrentLocation({ uniApi, action, highAccuracy: true })
  if (result.success) return result
  if (result.permission?.alreadyDenied) {
    await showPermissionGuide({ permissionLabel: '位置信息权限', action, uniApi })
  } else if (result.permission?.reason !== 'denied') {
    uniApi?.showToast?.({ title: '定位失败，请检查手机定位是否开启', icon: 'none' })
  }
  return null
}

// 页面自动加载时先查授权状态：会弹授权框就不去定位，等用户点击后再申请。
export const wouldPromptForLocationOnLoad = async ({ uniApi = globalThis.uni } = {}) => {
  // #ifdef APP-HARMONY
  if (typeof uniApi?.getAppAuthorizeSetting === 'function') {
    return uniApi.getAppAuthorizeSetting()?.locationAuthorized !== 'authorized'
  }
  // #endif
  // #ifdef MP-WEIXIN
  if (typeof uniApi?.getSetting === 'function') {
    // 只有从未选择过才会弹框；已拒绝时微信不再弹，由页面显示「去开启」。
    return new Promise((resolve) => {
      uniApi.getSetting({
        success: ({ authSetting = {} } = {}) => resolve(typeof authSetting?.[LOCATION_SCOPE] !== 'boolean'),
        fail: () => resolve(true)
      })
    })
  }
  // #endif
  return false
}

// 只在已授权时读取，不弹授权框。
export const getLocationIfAuthorized = async ({ uniApi = globalThis.uni } = {}) => {
  if (!uniApi || typeof uniApi.getSetting !== 'function' || typeof uniApi.getLocation !== 'function') {
    return null
  }

  const authorized = await new Promise((resolve) => {
    uniApi.getSetting({
      success: ({ authSetting = {} } = {}) => resolve(isLocationAuthorized(authSetting)),
      fail: () => resolve(false)
    })
  })

  if (!authorized) {
    return null
  }

  return new Promise((resolve) => {
    uniApi.getLocation({
      type: 'gcj02',
      success: (res) => {
        const latitude = Number(res?.latitude)
        const longitude = Number(res?.longitude)
        if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || (latitude === 0 && longitude === 0)) {
          resolve(null)
          return
        }
        resolve({ latitude, longitude })
      },
      fail: () => resolve(null)
    })
  })
}
