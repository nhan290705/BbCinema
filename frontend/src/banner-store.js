import { defaultBanners } from './data.js'
import { api } from './api.js'

const DB_NAME = 'bbcinema-media'
const KEY = 'homepage-banners-v1'
function database() {
  return new Promise((resolve, reject) => {
    if (!globalThis.indexedDB) { reject(new Error('Trình duyệt không hỗ trợ lưu ảnh. Hãy dùng trình duyệt thông thường.')); return }
    const open = indexedDB.open(DB_NAME, 1)
    open.onupgradeneeded = () => open.result.createObjectStore('settings')
    open.onsuccess = () => resolve(open.result)
    open.onerror = () => reject(new Error('Không mở được kho ảnh trên trình duyệt.'))
  })
}

export async function loadBanners(mode = 'demo', admin = false) {
  if (mode === 'live') return api.banners(admin)
  const db = await database()
  try {
    return await new Promise((resolve, reject) => {
      const transaction = db.transaction('settings', 'readonly')
      const read = transaction.objectStore('settings').get(KEY)
      read.onsuccess = () => resolve(read.result ?? defaultBanners)
      read.onerror = () => reject(read.error)
    })
  } finally { db.close() }
}

export async function saveBanners(banners, mode = 'demo', previous = []) {
  if (mode === 'live') return saveServerBanners(banners, previous)
  const db = await database()
  try {
    await new Promise((resolve, reject) => {
      const transaction = db.transaction('settings', 'readwrite')
      transaction.objectStore('settings').put(banners, KEY)
      transaction.oncomplete = resolve
      transaction.onerror = () => reject(new Error('Không lưu được banner. Kiểm tra dung lượng trình duyệt.'))
      transaction.onabort = () => reject(new Error('Lưu ảnh bị gián đoạn. Vui lòng thử lại.'))
    })
    try { localStorage.setItem('bbcinema:banner-revision', String(Date.now())) } catch { /* Trang hiện tại vẫn được cập nhật qua React. */ }
  } finally { db.close() }
  return banners
}

function bannerForm(banner, sortOrder) {
  const uploaded = /^data:image\/(png|jpeg);base64,/.exec(banner.image || '')
  const form = new FormData()
  const payload = {
    version: banner.version ?? null, title: banner.title, subtitle: banner.subtitle || '',
    eyebrow: banner.eyebrow || '', description: banner.description || '', image: uploaded ? null : banner.image,
    tone: banner.tone || 'green', meta: banner.meta || '', badge: banner.badge || 'P',
    active: banner.active, sortOrder, movieId: banner.movieId ? Number(banner.movieId) : null,
  }
  form.append('banner', new Blob([JSON.stringify(payload)], { type: 'application/json' }))
  if (uploaded) {
    const bytes = Uint8Array.from(atob(banner.image.slice(uploaded[0].length)), (character) => character.charCodeAt(0))
    form.append('image', new Blob([bytes], { type: `image/${uploaded[1]}` }), `banner.${uploaded[1] === 'png' ? 'png' : 'jpg'}`)
  }
  return form
}

async function saveServerBanners(next, previous) {
  const old = new Map(previous.map((banner) => [banner.id, banner]))
  const ids = new Set(next.map((banner) => banner.id))
  const added = next.filter((banner) => !old.has(banner.id))
  const removed = previous.filter((banner) => !ids.has(banner.id))
  const fields = ['title', 'subtitle', 'eyebrow', 'description', 'image', 'tone', 'meta', 'badge', 'active', 'movieId']
  const changed = next.filter((banner) => old.has(banner.id) && fields.some((key) => banner[key] !== old.get(banner.id)[key]))
  if (added.length + removed.length + changed.length > 1) throw new Error('Mỗi lần chỉ cập nhật một banner. Vui lòng tải lại và thử lại.')
  if (added.length) await api.createBanner(bannerForm(added[0], next.indexOf(added[0])))
  else if (removed.length) await api.deleteBanner(removed[0].id, removed[0].version)
  else if (changed.length) await api.updateBanner(changed[0].id, bannerForm(changed[0], next.indexOf(changed[0])))
  else if (next.some((banner, index) => banner.id !== previous[index]?.id)) {
    await api.orderBanners(next.map(({ id, version }) => ({ id, version })))
  }
  try { localStorage.setItem('bbcinema:banner-revision', String(Date.now())) } catch { /* Server remains the source of truth. */ }
  return api.banners(true)
}

export async function readBannerFile(file) {
  if (!file) throw new Error('Vui lòng chọn ảnh banner.')
  if (!['image/jpeg', 'image/png'].includes(file.type)) throw new Error('Chỉ hỗ trợ ảnh JPG hoặc PNG.')
  if (file.size > 5 * 1024 * 1024) throw new Error('Ảnh phải nhỏ hơn hoặc bằng 5 MB.')
  const image = await new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result)
    reader.onerror = () => reject(new Error('Không đọc được ảnh. Vui lòng chọn lại.'))
    reader.readAsDataURL(file)
  })
  await new Promise((resolve, reject) => {
    const preview = new Image()
    preview.onload = () => preview.width < 600 || preview.height < 200 ? reject(new Error('Ảnh cần rộng ít nhất 600 px và cao 200 px.')) : resolve()
    preview.onerror = () => reject(new Error('Tệp ảnh không hợp lệ hoặc đã bị hỏng.'))
    preview.src = image
  })
  return image
}
