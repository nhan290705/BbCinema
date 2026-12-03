import { useEffect, useId, useRef } from 'react'

const paths = {
  ticket: <><path d="M4 4h16v5a3 3 0 0 0 0 6v5H4v-5a3 3 0 0 0 0-6Z"/><path d="M15 4v2m0 3v2m0 3v2m0 3v1"/></>,
  film: <><rect x="3" y="3" width="18" height="18" rx="2"/><path d="M7 3v18M17 3v18M3 8h4m-4 8h4M17 8h4m-4 8h4M7 12h10"/></>,
  pin: <><path d="M20 10c0 6-8 11-8 11S4 16 4 10a8 8 0 1 1 16 0Z"/><circle cx="12" cy="10" r="2.5"/></>,
  chevron: <path d="m8 4 8 8-8 8"/>, down: <path d="m5 9 7 7 7-7"/>,
  search: <><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></>,
  user: <><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 8 0 0 1 16 0v2"/></>,
  clock: <><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></>,
  star: <path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1.1 6.2-5.6-3-5.6 3 1.1-6.2L3 9.6l6.2-.9Z"/>,
  play: <path d="m9 5 11 7-11 7Z"/>, pause: <><path d="M8 5v14M16 5v14"/></>,
  close: <path d="m6 6 12 12M6 18 18 6"/>, plus: <path d="M12 5v14M5 12h14"/>, minus: <path d="M5 12h14"/>,
  check: <path d="m5 12 4 4L19 6"/>, menu: <path d="M4 6h16M4 12h16M4 18h16"/>,
  calendar: <><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4M17 3v4M3 11h18m-13 5h.01M12 16h.01M16 16h.01"/></>,
  shield: <><path d="m12 3 8 3v6c0 5-8 9-8 9s-8-4-8-9V6Z"/><path d="m8 12 3 3 5-6"/></>,
  seat: <><rect x="6" y="3" width="12" height="12" rx="3"/><path d="M3 10v7a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7M6 19v3m12-3v3M3 15h18"/></>,
  popcorn: <><path d="m5 10 2 11h10l2-11ZM9 10l1 11m5-11-1 11"/><path d="M5 10a3 3 0 0 1-1-5 3 3 0 0 1 5-2 3 3 0 0 1 6 0 3 3 0 0 1 5 2 3 3 0 0 1-1 5"/></>,
  card: <><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M3 10h18M7 15h3"/></>,
  mail: <><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/></>,
  phone: <path d="m6 3 4 5-3 3a15 15 0 0 0 6 6l3-3 5 4-2 3C10 22 2 14 3 5Z"/>,
  upload: <><path d="M12 16V3m-5 5 5-5 5 5M4 16v5h16v-5"/></>,
  image: <><rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8" cy="8" r="1.5"/><path d="m3 17 6-6 4 4 3-3 5 5"/></>,
  trash: <><path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/></>,
  edit: <><path d="m15 4 5 5M4 20l5-1L21 7l-5-5L4 14ZM12 3H3v18h18v-9"/></>,
  eye: <><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7Z"/><circle cx="12" cy="12" r="3"/></>,
  info: <><circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7h.01"/></>,
  logout: <><path d="M9 4H4v16h5M13 8l4 4-4 4M8 12h13"/></>,
  gift: <><rect x="3" y="8" width="18" height="4" rx="1"/><path d="M5 12v9h14v-9M12 8v13"/><path d="M12 8S4 9 5 4s7 0 7 4Zm0 0s8 1 7-4-7 0-7 4Z"/></>,
  download: <><path d="M12 3v13m-5-5 5 5 5-5M4 17v4h16v-4"/></>,
  sparkles: <><path d="m12 3 2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5ZM20 2v4m-2-2h4"/></>,
  lock: <><rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3M12 14v3"/></>,
  heart: <path d="M12 21 3 12A5.5 5.5 0 0 1 12 4a5.5 5.5 0 0 1 9 8Z"/>,
  refresh: <><path d="M20 8a8 8 0 1 0 0 8M20 3v5h-5"/></>,
}

export function Icon({ name, size = 20, className = '', ...props }) {
  return <svg className={`icon ${className}`} width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" {...props}>{paths[name] || paths.film}</svg>
}

export function Button({ children, variant = 'primary', icon, className = '', busy = false, ...props }) {
  return <button type="button" className={`button button-${variant} ${className}`} {...props} disabled={busy || props.disabled}>{busy ? <span className="spinner"/> : icon ? <Icon name={icon}/> : null}{children}</button>
}

export function CinemaLogo({ className = '', ticket = false, alt = 'BB Cinema' }) {
  return <img className={`cinema-logo${ticket ? ' cinema-logo-ticket' : ''} ${className}`}
    src="/images/bb-cinema-logo.png" width="2000" height="2000" alt={alt}/>
}

export function Brand({ footer = false }) {
  return <a className={`brand ${footer ? 'brand-footer' : ''}`} href="#/" aria-label="BB Cinema – Trang chủ">
    <CinemaLogo/>
  </a>
}

export function Modal({ title, children, onClose, className = '' }) {
  const ref = useRef(null)
  const titleId = useId()
  const onCloseRef = useRef(onClose)
  onCloseRef.current = onClose
  useEffect(() => {
    const previous = document.activeElement
    const oldOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    const dialog = ref.current
    const getTargets = () => [...dialog.querySelectorAll('button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex="0"]')].filter((node) => node.getClientRects().length)
    ;(dialog.querySelector('[autofocus]') || getTargets()[0] || dialog).focus()
    const handle = (event) => {
      if (event.key === 'Escape') onCloseRef.current()
      if (event.key === 'Tab') {
        const targets = getTargets()
        if (!targets.length) { event.preventDefault(); dialog.focus(); return }
        if (event.shiftKey && document.activeElement === targets[0]) { event.preventDefault(); targets.at(-1).focus() }
        else if (!event.shiftKey && document.activeElement === targets.at(-1)) { event.preventDefault(); targets[0].focus() }
      }
    }
    document.addEventListener('keydown', handle)
    return () => { document.body.style.overflow = oldOverflow; document.removeEventListener('keydown', handle); if (previous?.isConnected) previous.focus() }
  }, [])
  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}><section ref={ref} className={`modal ${className}`} role="dialog" aria-modal="true" aria-labelledby={titleId} tabIndex={-1}><div className="modal-heading"><h2 id={titleId}>{title}</h2><button className="icon-button" aria-label="Đóng hộp thoại" onClick={onClose}><Icon name="close"/></button></div>{children}</section></div>
}

export function Empty({ icon = 'film', title = 'Chưa có dữ liệu', children, action }) {
  return <div className="empty-state"><span className="empty-icon"><Icon name={icon} size={36}/></span><h2>{title}</h2>{children && <p>{children}</p>}{action}</div>
}

export function Loading({ text = 'Đang chuẩn bị trải nghiệm điện ảnh…' }) {
  return <div className="loading-state" role="status"><span className="spinner"/>{text}</div>
}

export function Image({ src, alt = '', className = '', ...props }) {
  return <img src={src || '/images/placeholder.svg'} alt={alt} className={className} loading="lazy" onError={(event) => { event.currentTarget.onerror = null; event.currentTarget.src = '/images/placeholder.svg' }} {...props}/>
}

const ageLabels = {
  P: { text: 'P', description: 'Phù hợp với mọi lứa tuổi' },
  K: { text: 'K', description: 'Khán giả dưới 13 tuổi cần xem cùng cha mẹ hoặc người giám hộ' },
  T13: { text: '13+', description: 'Dành cho khán giả từ 13 tuổi trở lên' },
  T16: { text: '16+', description: 'Dành cho khán giả từ 16 tuổi trở lên' },
  T18: { text: '18+', description: 'Dành cho khán giả từ 18 tuổi trở lên' },
}

export function AgeBadge({ age = 'P' }) {
  const rating = ageLabels[age]
  if (!rating) return null
  return <span className={`age-badge age-${age}`} title={rating.description}>
    {rating.text}
  </span>
}
export function Field({ label, error, children, hint }) {
  return <label className="field"><span>{label}</span>{children}{hint && <small className="field-hint">{hint}</small>}{error && <small className="field-error" role="alert">{error}</small>}</label>
}

export function SnackArt({ kind = 'couple' }) {
  const cups = kind === 'solo' ? [150] : kind === 'family' ? [32, 165, 208] : [40, 174]
  return <svg className="snack-art" viewBox="0 0 260 185" aria-hidden="true"><ellipse cx="130" cy="163" rx="100" ry="12" fill="#0a4640" opacity=".08"/>{cups.map((x, i) => <g key={x} transform={`translate(${x} ${i % 2 ? 28 : 17}) rotate(${i % 2 ? 7 : -7} 20 80)`}><path d="m0 44 8 88h43l8-88Z" fill="#086b64"/><path d="m6 48 8 77h12l-4-77Z" fill="#0abab5"/><ellipse cx="30" cy="44" rx="31" ry="6" fill="#80ddd0"/><path d="m30 44 4-42h14" fill="none" stroke="#f99e90" strokeWidth="5"/><text x="13" y="93" fill="white" fontSize="15" fontWeight="800">BB</text></g>)}<g transform="translate(76 18)"><path d="m0 62 13 94h75l14-94Z" fill="#f0aa74"/><path d="m16 62 9 94h14l-3-94Zm43 0-2 94h14l8-94Z" fill="#fff1d4"/><g fill="#ffdf98" stroke="#d99b53" strokeWidth="1">{[[4, 57], [17, 43], [36, 50], [53, 36], [72, 46], [90, 54], [7, 39], [30, 30], [51, 56], [75, 25], [92, 37], [16, 19], [44, 16]].map(([x, y]) => <path key={`${x}-${y}`} d={`M${x} ${y}c-10-13 1-20 8-13 11-7 20 3 11 11 3 12-14 15-19 2Z`}/>)}</g><circle cx="51" cy="108" r="22" fill="#fff8e7"/><text x="35" y="114" fontSize="19" fontWeight="800" fill="#087c73">BB</text></g></svg>
}
