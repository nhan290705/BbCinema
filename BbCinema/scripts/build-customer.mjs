import { copyFileSync, cpSync, existsSync, mkdirSync, rmSync } from 'node:fs'
import { dirname, isAbsolute, relative, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import { spawnSync } from 'node:child_process'

const backend = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const frontend = resolve(backend, '..', 'frontend')
const output = resolve(backend, 'target', 'customer-dist')
const destination = resolve(backend, 'src', 'main', 'resources', 'static', 'customer')
const frontendImages = resolve(frontend, 'public', 'images')
const logoSource = resolve(backend, 'uploads', 'template', 'LogoBB.png')
const logoAsset = resolve(frontendImages, 'bb-cinema-logo.png')
const images = resolve(backend, 'src', 'main', 'resources', 'static', 'images')
for (const target of [output, destination, images]) {
  const path = relative(backend, target)
  if (!path || path.startsWith(`..${sep}`) || isAbsolute(path)) throw new Error('Build target must stay inside BbCinema.')
}
const vite = resolve(frontend, 'node_modules', 'vite', 'bin', 'vite.js')
if (!existsSync(vite)) throw new Error('Chạy npm install trong thư mục frontend trước khi build.')
// A checkout without local uploads can still use the checked-in artwork.
if (existsSync(logoSource)) copyFileSync(logoSource, logoAsset)
const result = spawnSync(process.execPath, [vite, 'build', '--base=/customer/', '--outDir', output, '--emptyOutDir'], {
  cwd: frontend, stdio: 'inherit', env: process.env,
})
if (result.error) throw result.error
if (result.status !== 0) process.exit(result.status || 1)
mkdirSync(destination, { recursive: true })
// Xóa bản build cũ: tên file có mã băm thay đổi mỗi lần build nên nếu không xóa, static/customer/assets sẽ phình ra.
rmSync(resolve(destination, 'assets'), { recursive: true, force: true })
cpSync(output, destination, { recursive: true, filter: (source) => relative(output, source).split(sep)[0] !== 'images' })
cpSync(frontendImages, images, { recursive: true })
console.log('Đã build giao diện khách hàng cho Spring Boot: /home')
