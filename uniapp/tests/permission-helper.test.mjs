import test from 'node:test'
import assert from 'node:assert/strict'

import { getLocationIfAuthorized } from '../utils/permission-helper.js'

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
    let getLocationCalled = false
    let authorizeCalled = false

    const location = await getLocationIfAuthorized({
      uniApi: {
        getSetting: ({ success }) => success({ authSetting }),
        authorize: () => {
          authorizeCalled = true
        },
        getLocation: () => {
          getLocationCalled = true
        }
      }
    })

    assert.equal(location, null)
    assert.equal(getLocationCalled, false)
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
