import test from 'node:test'
import assert from 'node:assert/strict'

import { getCurrentLocation, getLocationIfAuthorized, isLocationAuthorized, wouldPromptForLocationOnLoad } from '../utils/permission-helper.js'

test('getLocationIfAuthorized returns gcj02 coordinates when scope.userFuzzyLocation is authorized', async () => {
  let receivedType = ''
  let authorizeCalled = false

  const location = await getLocationIfAuthorized({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userFuzzyLocation': true } }),
      authorize: () => {
        authorizeCalled = true
      },
      getFuzzyLocation: ({ type, success }) => {
        receivedType = type
        success({ latitude: '31.234583', longitude: 121.507572 })
      }
    }
  })

  assert.equal(authorizeCalled, false)
  assert.equal(receivedType, 'gcj02')
  assert.deepEqual(location, { latitude: 31.234583, longitude: 121.507572 })
})

test('getLocationIfAuthorized returns null without calling getFuzzyLocation or authorize when unauthorized', async () => {
  for (const authSetting of [{}, { 'scope.userFuzzyLocation': false }]) {
    let fuzzyLocationCalled = false
    let authorizeCalled = false

    const location = await getLocationIfAuthorized({
      uniApi: {
        getSetting: ({ success }) => success({ authSetting }),
        authorize: () => {
          authorizeCalled = true
        },
        getFuzzyLocation: () => {
          fuzzyLocationCalled = true
        }
      }
    })

    assert.equal(location, null)
    assert.equal(fuzzyLocationCalled, false)
    assert.equal(authorizeCalled, false)
  }
})

test('getLocationIfAuthorized returns null when getFuzzyLocation fails', async () => {
  const location = await getLocationIfAuthorized({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userFuzzyLocation': true } }),
      getFuzzyLocation: ({ fail }) => fail({ errMsg: 'getFuzzyLocation:fail' })
    }
  })

  assert.equal(location, null)
})

test('getCurrentLocation asks for the fuzzy scope and never touches the precise API', async () => {
  let requestedScope = ''
  const result = await getCurrentLocation({
    uniApi: {
      getSetting: ({ success }) => success({ authSetting: { 'scope.userLocation': true } }),
      authorize: ({ scope, success }) => {
        requestedScope = scope
        success()
      },
      getLocation: () => assert.fail('precise location is not available to this mini program'),
      getFuzzyLocation: ({ type, success }) => {
        assert.equal(type, 'gcj02')
        success({ latitude: 31.23, longitude: 121.5 })
      }
    }
  })

  assert.equal(requestedScope, 'scope.userFuzzyLocation')
  assert.deepEqual(result, { success: true, location: { latitude: 31.23, longitude: 121.5 } })
})

test('getCurrentLocation reports failure without prompting when the base library lacks fuzzy location', async () => {
  const result = await getCurrentLocation({
    uniApi: { authorize: () => assert.fail('must not prompt for an unsupported API') }
  })

  assert.equal(result.success, false)
  assert.equal(result.permission, undefined)
})

test('isLocationAuthorized only accepts the scope used to read the location', () => {
  assert.equal(isLocationAuthorized({ 'scope.userFuzzyLocation': true }), true)
  assert.equal(isLocationAuthorized({ 'scope.userLocation': true }), false)
  assert.equal(isLocationAuthorized(undefined), false)
})

test('automatic loading skips location until the system permission is granted', () => {
  const withStatus = (locationAuthorized) => ({
    uniApi: { getAppAuthorizeSetting: () => ({ locationAuthorized }) }
  })

  assert.equal(wouldPromptForLocationOnLoad(withStatus('not determined')), true)
  assert.equal(wouldPromptForLocationOnLoad(withStatus('denied')), true)
  assert.equal(wouldPromptForLocationOnLoad(withStatus('authorized')), false)
  assert.equal(wouldPromptForLocationOnLoad({ uniApi: {} }), false)
})
