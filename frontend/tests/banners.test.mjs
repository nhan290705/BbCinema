import test from 'node:test'
import assert from 'node:assert/strict'
import { api, ApiError } from '../src/api.js'
import { loadBanners, saveBanners } from '../src/banner-store.js'

const sample = { id: 7, version: 2, title: 'Cuộc hẹn điện ảnh', image: '/images/dune-hero.jpg', active: true, tone: 'green' }
const json = (value, status = 200) => new Response(status === 204 ? null : JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } })
function mockServer(t, respond) {
  const calls = []
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/auth/csrf') return json({ headerName: 'X-CSRF-TOKEN', token: 'banner-csrf' })
    calls.push({ path, options })
    return respond(path, options)
  })
  return calls
}

test('Banner công khai và banner quản trị lấy từ máy chủ, không dùng IndexedDB', async (t) => {
  const calls = mockServer(t, () => json([sample]))
  assert.deepEqual(await loadBanners('live'), [sample])
  assert.deepEqual(await loadBanners('live', true), [sample])
  assert.deepEqual(calls.map((call) => call.path), ['/api/banners', '/api/admin/banners'])
})

test('Tải ảnh banner gửi multipart và CSRF, không ghi ảnh base64 vào JSON', async (t) => {
  const image = 'data:image/png;base64,iVBORw0KGgo='
  const calls = mockServer(t, (path, options) => json(path === '/api/admin/banners' && options.method === 'GET' ? [sample] : sample))
  assert.deepEqual(await saveBanners([{ ...sample, id: 'new', image }], 'live', []), [sample])
  const upload = calls[0].options
  assert.equal(upload.method, 'POST')
  assert.equal(upload.headers['X-CSRF-TOKEN'], 'banner-csrf')
  assert.equal(upload.headers['Content-Type'], undefined)
  assert.ok(upload.body instanceof FormData)
  const metadata = JSON.parse(await upload.body.get('banner').text())
  assert.equal(metadata.image, null)
  assert.equal(upload.body.get('image').type, 'image/png')
  assert.equal(upload.credentials, 'same-origin')
})

test('Sửa, xóa và sắp xếp banner gửi đúng version của dữ liệu đang xem', async (t) => {
  const other = { ...sample, id: 8, version: 4 }
  const calls = mockServer(t, (path, options) => options.method === 'DELETE' ? json(null, 204) : json([sample, other]))
  await saveBanners([{ ...sample, active: false }, other], 'live', [sample, other])
  assert.equal(calls[0].path, '/api/admin/banners/7')
  assert.equal(JSON.parse(await calls[0].options.body.get('banner').text()).version, 2)
  calls.length = 0
  await saveBanners([other], 'live', [sample, other])
  assert.equal(calls[0].path, '/api/admin/banners/7?version=2')
  calls.length = 0
  await saveBanners([other, sample], 'live', [sample, other])
  assert.equal(calls[0].path, '/api/admin/banners/order')
  assert.deepEqual(JSON.parse(calls[0].options.body), { banners: [{ id: 8, version: 4 }, { id: 7, version: 2 }] })
})

test('Lỗi quyền ghi banner được giữ nguyên, không giả lập lưu thành công trên trình duyệt', async (t) => {
  mockServer(t, () => json({ message: 'Chỉ quản trị viên được chỉnh sửa banner' }, 403))
  await assert.rejects(api.deleteBanner(7, 2), (error) => error instanceof ApiError && error.status === 403)
})
