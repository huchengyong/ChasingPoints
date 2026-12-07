import UQRCode from 'uqrcodejs'

const MIN_QR_SIZE = 120
const MAX_QR_SIZE = 1024

export const buildLocalQRCodePlan = ({
  canvasId = '',
  content = '',
  size = 240
} = {}) => {
  const normalizedCanvasId = String(canvasId || '').trim()
  const normalizedContent = String(content || '').trim()
  const normalizedSize = Math.min(
    MAX_QR_SIZE,
    Math.max(MIN_QR_SIZE, Number(size) || 240)
  )

  if (!normalizedCanvasId) {
    throw new Error('二维码画布不可用')
  }
  if (!normalizedContent) {
    throw new Error('二维码内容无效')
  }

  return {
    canvasId: normalizedCanvasId,
    content: normalizedContent,
    size: normalizedSize
  }
}

export const renderLocalQRCode = ({
  canvasId,
  content,
  size,
  component,
  uniApi = globalThis.uni,
  QRCode = UQRCode
} = {}) => {
  const plan = buildLocalQRCodePlan({ canvasId, content, size })
  if (!uniApi || typeof uniApi.createCanvasContext !== 'function') {
    throw new Error('当前端暂不支持本地二维码')
  }

  const qr = new QRCode()
  qr.data = plan.content
  qr.size = plan.size
  // 微信/系统相机需要码四周留白才能定位；uqrcodejs 默认 margin=0，码会顶到画布边缘
  qr.margin = Math.round(plan.size * 0.08)
  // 不依赖画布/主题底色，固定纯黑白
  qr.backgroundColor = '#FFFFFF'
  qr.foregroundColor = '#000000'
  qr.make()
  qr.canvasContext = component === undefined
    ? uniApi.createCanvasContext(plan.canvasId)
    : uniApi.createCanvasContext(plan.canvasId, component)
  qr.drawCanvas()
  return plan
}

// 微信小程序下 Vue3 的 nextTickMP 可能因其他 pending 组件实例永久挂起，
// 用短超时兜底确保二维码绘制和 loading 结束不会被永久阻塞。
export const waitForQRCodeCanvasReady = (nextTickFn, timeoutMs = 80) => {
  const tickPromise = typeof nextTickFn === 'function'
    ? Promise.resolve().then(() => nextTickFn())
    : Promise.resolve()
  let timer = null
  const fallback = new Promise((resolve) => {
    timer = setTimeout(resolve, timeoutMs)
  })
  return Promise.race([tickPromise, fallback]).finally(() => {
    if (timer !== null) clearTimeout(timer)
  })
}
