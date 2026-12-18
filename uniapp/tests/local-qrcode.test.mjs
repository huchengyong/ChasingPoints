import test from 'node:test'
import assert from 'node:assert/strict'

import {
  buildLocalQRCodePlan,
  renderLocalQRCode,
  waitForQRCodeCanvasReady
} from '../utils/local-qrcode.js'

test('local QR render plan keeps arbitrary match or referee payload local and bounded', () => {
  assert.deepEqual(buildLocalQRCodePlan({
    canvasId: 'match-invite-code',
    content: 'signed.match.invite',
    size: 240
  }), {
    canvasId: 'match-invite-code',
    content: 'signed.match.invite',
    size: 240
  })
  assert.equal(buildLocalQRCodePlan({
    canvasId: 'referee-code',
    content: 'referee-join-token',
    size: 99999
  }).size, 1024)
  assert.throws(() => buildLocalQRCodePlan({ content: 'x' }), /画布/)
  assert.throws(() => buildLocalQRCodePlan({ canvasId: 'x' }), /内容/)
})

test('local QR renderer draws through Uni canvas without a third-party image request', () => {
  const calls = []
  class FakeQRCode {
    make() {
      calls.push('make')
    }

    drawCanvas() {
      calls.push('draw')
    }
  }
  const settings = {}
  const context = { kind: 'canvas' }
  const plan = renderLocalQRCode({
    canvasId: 'match-invite-code',
    content: 'signed.match.invite',
    size: 200,
    QRCode: class extends FakeQRCode {
      make() {
        settings.margin = this.margin
        settings.backgroundColor = this.backgroundColor
        settings.foregroundColor = this.foregroundColor
        super.make()
      }
    },
    uniApi: {
      createCanvasContext(canvasId) {
        calls.push(canvasId)
        return context
      }
    }
  })

  assert.deepEqual(plan, {
    canvasId: 'match-invite-code',
    content: 'signed.match.invite',
    size: 200
  })
  assert.deepEqual(calls, ['make', 'match-invite-code', 'draw'])
  // 静默区与纯黑白是微信/系统相机能识别的前提
  assert.deepEqual(settings, {
    margin: 16,
    backgroundColor: '#FFFFFF',
    foregroundColor: '#000000'
  })
})

test('waitForQRCodeCanvasReady resolves promptly and unblocks permanently pending nextTick', async () => {
  let called = false
  await waitForQRCodeCanvasReady(async () => {
    called = true
  }, 80)
  assert.equal(called, true)

  const startedAt = Date.now()
  await waitForQRCodeCanvasReady(() => new Promise(() => {}), 25)
  const elapsed = Date.now() - startedAt
  assert.ok(elapsed >= 15 && elapsed < 300, `expected fallback timeout to unblock pending nextTick, got ${elapsed}ms`)

  await waitForQRCodeCanvasReady(null, 25)
})
