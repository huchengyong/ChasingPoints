import test from 'node:test'
import assert from 'node:assert/strict'

import { getCurrentLocation, getLocationIfAuthorized, isLocationAuthorized, wouldPromptForLocationOnLoad } from '../utils/permission-helper.js'

test('getLocationIfAuthorized returns gcj02 coordinates when scope.userLocation is authorized', async () => {
  let receivedType = ''
  let authorizeCalled = false

  const location = await getLocationIfAuthorized({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userLocation': true } }),
      authorize: () => {
        authorizeCalled = true
      },
      getLocation: ({ type, success }) => {
        receivedType = type
        success({ latitude: '31.234583', longitude: 121.507572 })
      }
    }
  })

  assert.equal(authorizeCalled, false)
  assert.equal(receivedType, 'gcj02')
  assert.deepEqual(location, { latitude: 31.234583, longitude: 121.507572 })
})

test('getLocationIfAuthorized returns null without calling getLocation or authorize when unauthorized', async () => {
  for (const authSetting of [{}, { 'scope.userLocation': false }]) {
    let locationCalled = false
    let authorizeCalled = false

    const location = await getLocationIfAuthorized({
      uniApi: {
        getSetting: ({ success }) => success({ authSetting }),
        authorize: () => {
          authorizeCalled = true
        },
        getLocation: () => {
          locationCalled = true
        }
      }
    })

    assert.equal(location, null)
    assert.equal(locationCalled, false)
    assert.equal(authorizeCalled, false)
  }
})

test('getLocationIfAuthorized returns null when getLocation fails', async () => {
  const location = await getLocationIfAuthorized({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userLocation': true } }),
      getLocation: ({ fail }) => fail({ errMsg: 'getLocation:fail' })
    }
  })

  assert.equal(location, null)
})

test('getCurrentLocation asks for the precise scope and leaves high accuracy off by default', async () => {
  let requestedScope = ''
  const result = await getCurrentLocation({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userFuzzyLocation': true } }),
      authorize: ({ scope, success }) => {
        requestedScope = scope
        success()
      },
      getLocation: ({ success, fail, ...options }) => {
        assert.deepEqual(options, { type: 'gcj02' })
        success({ latitude: 31.23, longitude: 121.5 })
      }
    }
  })

  assert.equal(requestedScope, 'scope.userLocation')
  assert.deepEqual(result, { success: true, location: { latitude: 31.23, longitude: 121.5 } })
})

test('getCurrentLocation requests high accuracy when asked', async () => {
  const result = await getCurrentLocation({
    highAccuracy: true,
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userLocation': true } }),
      authorize: () => assert.fail('already authorized'),
      getLocation: ({ success, fail, ...options }) => {
        assert.equal(options.type, 'gcj02')
        assert.equal(options.isHighAccuracy, true)
        assert.ok(options.highAccuracyExpireTime >= 3000, '微信要求不低于 3000 毫秒')
        success({ latitude: 31.23, longitude: 121.5, accuracy: 30 })
      }
    }
  })

  assert.deepEqual(result, { success: true, location: { latitude: 31.23, longitude: 121.5 } })
})

test('getCurrentLocation tells an earlier refusal apart from one made just now', async () => {
  const earlier = await getCurrentLocation({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userLocation': false } }),
      authorize: () => assert.fail('must not ask again after a refusal'),
      showModal: () => assert.fail('the caller decides whether to show the guide'),
      getLocation: () => assert.fail('must not locate without permission')
    }
  })
  assert.equal(earlier.permission.reason, 'denied')
  assert.equal(earlier.permission.alreadyDenied, true)

  let guideShown = 0
  const justNow = await getCurrentLocation({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: {} }),
      authorize: ({ fail }) => fail({ errMsg: 'authorize:fail auth deny' }),
      showModal: ({ success }) => {
        guideShown += 1
        success({ confirm: false })
      },
      getLocation: () => assert.fail('must not locate without permission')
    }
  })
  assert.equal(guideShown, 1)
  assert.equal(justNow.permission.reason, 'denied')
  assert.equal(justNow.permission.alreadyDenied, undefined)
})

test('getCurrentLocation reports failure without prompting when the platform lacks location', async () => {
  const result = await getCurrentLocation({
    uniApi: { authorize: () => assert.fail('must not prompt for an unsupported API') }
  })

  assert.equal(result.success, false)
  assert.equal(result.permission, undefined)
})

test('isLocationAuthorized only accepts the scope used to read the location', () => {
  assert.equal(isLocationAuthorized({ 'scope.userLocation': true }), true)
  assert.equal(isLocationAuthorized({ 'scope.userFuzzyLocation': true }), false)
  assert.equal(isLocationAuthorized(undefined), false)
})

test('automatic loading on HarmonyOS skips location until the system permission is granted', async () => {
  const withStatus = (locationAuthorized) => ({
    uniApi: { getAppAuthorizeSetting: () => ({ locationAuthorized }) }
  })

  assert.equal(await wouldPromptForLocationOnLoad(withStatus('not determined')), true)
  assert.equal(await wouldPromptForLocationOnLoad(withStatus('denied')), true)
  assert.equal(await wouldPromptForLocationOnLoad(withStatus('authorized')), false)
  assert.equal(await wouldPromptForLocationOnLoad({ uniApi: {} }), false)
})

test('automatic loading in the mini program skips location only while WeChat would still prompt', async () => {
  const withSetting = (authSetting) => ({
    uniApi: { getSetting: ({ success }) => success({ authSetting }) }
  })

  assert.equal(await wouldPromptForLocationOnLoad(withSetting({})), true)
  assert.equal(await wouldPromptForLocationOnLoad(withSetting({ 'scope.userLocation': true })), false)
  assert.equal(await wouldPromptForLocationOnLoad(withSetting({ 'scope.userLocation': false })), false)
  assert.equal(await wouldPromptForLocationOnLoad({ uniApi: { getSetting: ({ fail }) => fail() } }), true)
})
