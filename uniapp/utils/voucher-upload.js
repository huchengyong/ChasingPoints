import { getQiniuUploadToken } from '@/api/user.js'
import {
  getFileExtensionFromPath,
  normalizeQiniuUploadResult,
  normalizeQiniuUploadTokenResponse,
  uploadAvatarToQiniu
} from './settings-profile.js'

const VOUCHER_IMAGE_MAX_EDGE = 1600
const VOUCHER_IMAGE_QUALITY = 85

const getImageInfo = (uniApi, src) => new Promise((resolve, reject) => {
  uniApi.getImageInfo({ src, success: resolve, fail: reject })
})

const compressImage = (uniApi, options) => new Promise((resolve, reject) => {
  uniApi.compressImage({ ...options, success: resolve, fail: reject })
})

export const prepareVoucherImage = async (filePath, uniApi = typeof uni !== 'undefined' ? uni : null) => {
  const trimmed = String(filePath || '').trim()
  if (!trimmed) return ''
  if (!uniApi || typeof uniApi.getImageInfo !== 'function' || typeof uniApi.compressImage !== 'function') {
    return trimmed
  }
  try {
    const info = await getImageInfo(uniApi, trimmed)
    const width = Number(info?.width) || 0
    const height = Number(info?.height) || 0
    const longest = Math.max(width, height)
    if (longest <= 0 || longest <= VOUCHER_IMAGE_MAX_EDGE) {
      return trimmed
    }
    const scale = VOUCHER_IMAGE_MAX_EDGE / longest
    const compressed = await compressImage(uniApi, {
      src: trimmed,
      quality: VOUCHER_IMAGE_QUALITY,
      compressedWidth: Math.max(1, Math.round(width * scale)),
      compressedHeight: Math.max(1, Math.round(height * scale))
    })
    return compressed?.tempFilePath || trimmed
  } catch (error) {
    return trimmed
  }
}

export const uploadVoucherImages = async (filePaths = [], uniApi = typeof uni !== 'undefined' ? uni : null) => {
  const list = (Array.isArray(filePaths) ? filePaths : []).filter(Boolean).slice(0, 3)
  if (list.length === 0) {
    throw new Error('请至少选择 1 张开台订单截图')
  }
  const urls = []
  for (const rawPath of list) {
    if (/^https?:\/\//i.test(rawPath)) {
      urls.push(rawPath)
      continue
    }
    const prepared = await prepareVoucherImage(rawPath, uniApi)
    const ext = getFileExtensionFromPath(prepared || rawPath)
    const tokenRes = await getQiniuUploadToken(ext, 'table_voucher')
    if (!tokenRes?.success) {
      throw new Error(tokenRes?.message || '获取上传凭证失败')
    }
    const cred = normalizeQiniuUploadTokenResponse(tokenRes)
    if (!cred.uploadToken || !cred.key || !cred.domain) {
      throw new Error('上传凭证不完整')
    }
    const uploaded = await uploadAvatarToQiniu({
      filePath: prepared,
      uploadUrl: cred.uploadUrl,
      uploadToken: cred.uploadToken,
      key: cred.key
    })
    const finalUrl = normalizeQiniuUploadResult({
      domain: cred.domain,
      key: uploaded.key || cred.key
    })
    if (!finalUrl) {
      throw new Error('生成凭证图片地址失败')
    }
    urls.push(finalUrl)
  }
  return urls
}
