import { defaultBanners } from './data.js'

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

export async function loadBanners() {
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

export async function saveBanners(banners) {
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
}

export async function readBannerFile(file) {
  if (!file) throw new Error('Vui lòng chọn ảnh banner.')
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) throw new Error('Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.')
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
