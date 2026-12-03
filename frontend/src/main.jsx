import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.jsx'

const adminPage = { '/admin/banners': 'banners', '/admin/schedule-proposals': 'schedule-proposals' }[location.pathname]
if (adminPage) {
  document.body.classList.add('admin-workspace')
  document.body.dataset.adminPage = adminPage
  for (const href of ['/admin.css', '/brand.css']) {
    const style = document.createElement('link')
    style.rel = 'stylesheet'
    style.href = href
    document.head.append(style)
  }
  const shell = document.createElement('script')
  shell.src = '/admin-shell.js'
  document.head.append(shell)
}

createRoot(document.getElementById('root')).render(<StrictMode><App/></StrictMode>)
