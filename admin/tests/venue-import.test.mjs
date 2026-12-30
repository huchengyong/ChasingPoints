import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { readSheet } from 'read-excel-file/universal-single-thread'

import { buildVenueCreateItem } from '../src/utils/venue-form.ts'
import { VENUE_IMPORT_COLUMNS, VENUE_IMPORT_MAX_ROWS, parseVenueImportSheet } from '../src/utils/venue-import.ts'

const header = ['球馆名称*', '城市*', '区域', '详细地址*', '纬度', '经度', '联系电话', '球桌数量', '营业时间', '价格区间', '球馆简介']
const row = (overrides = {}) => {
  const values = {
    球馆名称: '星轨台球', 城市: '深圳市', 区域: '南山区', 详细地址: '科苑路 8 号', 纬度: 22.5408, 经度: 113.9172,
    联系电话: '0755-12345678', 球桌数量: 18, 营业时间: '10:00-02:00', 价格区间: '38-68 元/小时', 球馆简介: null, ...overrides
  }
  return header.map((title) => values[title.replace('*', '')])
}

test('template header matches the columns the importer understands, and has no sample rows', async () => {
  const sheet = await readSheet(await readFile(new URL('../src/assets/venue-import-template.xlsx', import.meta.url)))
  assert.equal(sheet.length, 1)
  assert.deepEqual(sheet[0].map((title) => title.replace('*', '')).sort(), [...VENUE_IMPORT_COLUMNS].sort())
  assert.deepEqual(sheet[0].filter((title) => title.endsWith('*')), ['球馆名称*', '城市*', '详细地址*'])
})

test('parses text and number cells into a create payload', () => {
  const [parsed] = parseVenueImportSheet([header, row({ 联系电话: 13800138000, 球桌数量: ' 18 ' })])
  assert.equal(parsed.error, '')
  assert.equal(parsed.rowNumber, 2)
  assert.deepEqual(buildVenueCreateItem(parsed.form), {
    name: '星轨台球', city: '深圳市', district: '南山区', address: '科苑路 8 号', latitude: 22.5408, longitude: 113.9172,
    phone: '13800138000', images: [], business_hours: '10:00-02:00', table_count: 18, price_range: '38-68 元/小时', description: ''
  })
})

test('column order is free, extra columns are ignored, optional columns can be missing', () => {
  const [parsed] = parseVenueImportSheet([['备注', '详细地址', '城市', '球馆名称'], ['x', '科苑路 8 号', '深圳', '星轨台球']])
  assert.equal(parsed.error, '')
  assert.equal(parsed.form.name, '星轨台球')
  assert.equal(parsed.form.latitude, 0)
})

test('keeps Excel row numbers across blank rows and reports each bad row', () => {
  const rows = parseVenueImportSheet([
    header,
    row(),
    header.map(() => null),
    row({ 球馆名称: ' ' }),
    row({ 经度: null }),
    row({ 纬度: 113.9172, 经度: 22.5408 }),
    row({ 球桌数量: '18台' }),
    row({ 价格区间: new Date('2026-03-08') })
  ])
  assert.deepEqual(rows.map((item) => item.rowNumber), [2, 4, 5, 6, 7, 8])
  const patterns = [/^$/, /球馆名称/, /同时填写/, /有效服务范围/, /球桌数量/, /价格区间.*日期/]
  rows.forEach((item, index) => assert.match(item.error, patterns[index]))
})

test('rejects sheets that cannot be imported at all', () => {
  assert.throws(() => parseVenueImportSheet([]), /球馆名称.*城市.*详细地址/)
  assert.throws(() => parseVenueImportSheet([['球馆名称', '城市'], ['a', 'b']]), /「详细地址」/)
  assert.throws(() => parseVenueImportSheet([header]), /没有球馆数据/)
  assert.throws(() => parseVenueImportSheet([header, ...Array.from({ length: VENUE_IMPORT_MAX_ROWS + 1 }, () => row())]), /最多导入 500 家/)
})
