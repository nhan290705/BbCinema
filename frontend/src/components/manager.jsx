import { Fragment, useEffect, useRef, useState } from 'react'
import { api, request } from '../api.js'
import { dateKey, money, seatTypeLabel } from '../lib.js'
import { Button, CinemaLogo, Empty, Field, Icon, Loading } from './ui.jsx'
import { IncidentList, useData } from './staff.jsx'
import { ManagerApprovalQueue, ManagerCatalogProposal } from './manager-approvals.jsx'
import './manager.css'
import './manager-shell.css'

const management = '/api/manager/management'
const operations = '/api/manager/operations'
const query = (params) => new URLSearchParams(Object.entries(params).filter(([, value]) => value !== '' && value != null))
const apiUrl = (base, params) => `${base}?${query(params)}`
const change = (path, body, method = 'POST') => request(path, { method, body })
const fmt = (value) => value ? `${value.slice(8, 10)}/${value.slice(5, 7)}/${value.slice(0, 4)} ${value.slice(11, 16)}`.trim() : '—'
const frac = (sold, total) => total ? `${Math.round(100 * sold / total)}%` : '—'
const label = {
  OPEN_FOR_SALE: 'Đang bán', SCHEDULED: 'Đã lên lịch', CANCELLED: 'Đã hủy', COMPLETED: 'Hoàn tất',
  AWAITING_CLOSE: 'Chờ chốt tiền', IN_PROGRESS: 'Đang trong ca', AWAITING_CONFIRMATION: 'Chờ nhân viên xác nhận',
  AWAITING_HANDOFF: 'Chờ bàn giao ca', MISSED_CONFIRMATION: 'Chưa xác nhận ca', ABSENT: 'Vắng mặt',
  ACTIVE: 'Hoạt động', LOCKED: 'Đã khóa', MAINTENANCE: 'Bảo trì', INACTIVE: 'Ngừng hoạt động',
  AVAILABLE: 'Khả dụng', BLOCKED: 'Khóa lượt bán mới', BROKEN: 'Ghế hỏng',
  PAUSED: 'Tạm ngừng bán', OUT_OF_STOCK: 'Hết hàng',
  PENDING_APPROVAL: 'Chờ Admin duyệt', DRAFT: 'Chờ Admin duyệt', APPROVED: 'Đã duyệt · đã áp dụng', REJECTED: 'Từ chối',
  CASH_AT_COUNTER: 'Tiền mặt tại quầy', DEMO_QR: 'QR mô phỏng', POS_COUNTER: 'Tại quầy', ONLINE_APP: 'Online',
  CHECK_IN: 'Kiểm vé', SERVE_COMBO: 'Giao combo', RESEND_TICKET: 'Gửi lại vé', REPRINT_TICKET: 'In lại vé',
  ASSIGN_SHIFT: 'Phân ca', MOVE_SHIFT: 'Điều chỉnh ca', CONFIRM_SHIFT: 'Xác nhận ca', HANDOFF_SHIFT: 'Bàn giao ca',
  MARK_SHIFT_ABSENT: 'Ghi nhận vắng ca', CLOSE_SHIFT: 'Chốt ca', STOCK_ADJUST: 'Điều chỉnh tồn',
  ROOM_STATUS: 'Đổi trạng thái phòng', SEAT_STATUS: 'Đổi trạng thái ghế', PROPOSE_SHOWTIME: 'Đề xuất lịch',
  CREATE_SHOWTIME: 'Tạo suất chiếu', UPDATE_SHOWTIME: 'Sửa / dời suất chiếu', SHOWTIME_STATUS: 'Đổi trạng thái suất',
  REVIEW_SHOWTIME: 'Duyệt đề xuất', HELD: 'Đang giữ', SOLD: 'Đã bán',
  PAID: 'Đã thanh toán', PENDING: 'Chờ thanh toán', EXPIRED: 'Hết hạn', FAILED: 'Thất bại', REFUNDED: 'Đã hoàn tiền',
  REFUND_ORDER: 'Hoàn tiền đơn', CUSTOMER_CANCEL: 'Khách tự hủy', SHOWTIME_CANCELLED: 'Rạp hủy suất', MANAGER: 'Quản lý hoàn tiền',
  SERVICE: 'Dịch vụ', COMBO: 'Combo', POPCORN: 'Bắp rang', DRINK: 'Nước uống', SNACK: 'Đồ ăn nhẹ',
  OPEN: 'Mới tiếp nhận', IN_PROGRESS: 'Đang xử lý', CLOSED: 'Đã đóng', MAINTENANCE: 'Bảo trì',
}
const text = (value) => label[value] || (value == null || value === '' ? '—' : value)

function Result({ resource, children, empty = 'Chưa có dữ liệu phù hợp.' }) {
  if (resource.error) return <p className="form-alert" role="alert">{resource.error}</p>
  if (!resource.data) return <Loading/>
  if (Array.isArray(resource.data) && !resource.data.length) return <p>{empty}</p>
  return children(resource.data)
}

function Table({ columns, rows, render }) {
  return <div className="manager-table-scroll"><table className="manager-table">
    <thead><tr>{columns.map((column) => <th key={column} scope="col">{column}</th>)}</tr></thead>
    <tbody>{rows.map((row, index) => <tr key={row.id ?? row.code ?? index}>
      {render(row).map((item, cell) => <td key={cell}>{item}</td>)}
    </tr>)}</tbody>
  </table></div>
}

function Day({ name, value, onChange }) {
  return <Field label={name}><input type="date" value={value} required onChange={(event) => {
    if (event.target.value) onChange(event.target.value)
  }}/></Field>
}

function Reason({ label = 'Lý do' }) {
  return <Field label={label}><textarea name="reason" required maxLength={1000}/></Field>
}

function ActionForm({ label, action, onDone, children, danger = false }) {
  const [status, setStatus] = useState(null)
  const [busy, setBusy] = useState(false)
  const submit = async (event) => {
    event.preventDefault()
    const form = event.currentTarget
    const values = Object.fromEntries(new FormData(form))
    setBusy(true)
    setStatus(null)
    try {
      await action(values)
      setStatus({ message: 'Đã lưu thay đổi.' })
      onDone?.()
    } catch (error) { setStatus({ error: error.message }) } finally { setBusy(false) }
  }
  return <form className="manager-action-form" onSubmit={submit}>
    {children}
    <Button type="submit" busy={busy} variant={danger ? 'danger' : 'primary'}>{label}</Button>
    {status?.error && <p role="alert" className="form-alert">{status.error}</p>}
    {status?.message && <p role="status">{status.message}</p>}
  </form>
}

function Overview({ date, onDate, open }) {
  const overview = useData(apiUrl(`${management}/overview`, { date }))
  return <section className="staff-card">
    <h2>Tổng quan vận hành</h2><Day name="Ngày vận hành" value={date} onChange={onDate}/>
    <Result resource={overview}>{(data) => <>
      <div className="manager-metrics">
        {[
          ['Doanh thu ngày', money(data.dailyRevenue), 'reports'], ['Doanh thu tháng', money(data.monthlyRevenue), 'reports'],
          ['Vé đã bán', data.sold, 'schedule'], ['Suất chiếu trong ngày', data.showtimes.length, 'schedule'],
          ['Khách có giao dịch', data.customers, 'reports'], ['Doanh thu bắp nước', money(data.foodRevenue), 'reports'],
          ['Phòng hoạt động', data.rooms.filter((r) => r.status === 'ACTIVE').length, 'rooms'],
          ['Sự cố còn mở', data.incidents, 'maintenance'],
        ].map(([heading, amount, tab]) => <button key={heading} type="button" onClick={() => open(tab)}>
          <strong>{amount}</strong><span>{heading}</span>
        </button>)}
      </div>
      <section className="manager-revenue-card">
        <div className="manager-revenue-heading"><div><h3>Doanh thu theo ngày trong tháng</h3><p>Doanh thu chỉ tính thanh toán thành công của rạp.</p></div>
          <strong>{money(data.monthlyRevenue)}</strong></div>
        <div className="manager-revenue-chart" role="img" aria-label="Biểu đồ doanh thu từng ngày trong tháng">
          {data.revenueTrend.map((point) => {
            const peak = Math.max(1, ...data.revenueTrend.map((item) => Number(item.total)))
            const height = Math.max(3, Math.round(100 * Number(point.total) / peak))
            return <div className="manager-revenue-bar" key={point.date} title={`${point.date}: ${money(point.total)}`}>
              <i style={{ height: `${height}%` }}/><small>{point.date.slice(-2)}</small>
            </div>
          })}
        </div>
        <div className="manager-revenue-legend"><span>Doanh thu vé <b>{money(data.ticketRevenue)}</b></span>
          <span>Vé đã kiểm <b>{data.checkedIn}</b></span></div>
      </section>
      {!!data.olderIncidents && <button className="text-link" onClick={() => open('incidents')}>{data.olderIncidents} sự cố từ trước ngày này còn mở</button>}
      <Screenings rows={data.showtimes} onCheck={(id) => open('checks', id)}/>
    </>}</Result>
  </section>
}

function Screenings({ rows, onCheck, onEdit, onStatus }) {
  return <Table columns={['Suất chiếu', 'Tình trạng', 'Vé, lấp đầy', 'Nhân sự và cảnh báo', 'Thao tác']} rows={rows} render={(row) => [
    <><strong>{row.film}</strong><br/>{row.room} · {fmt(row.start)} – {row.end.slice(11, 16)}</>,
    text(row.status), <>{row.sold}/{row.capacity} · {frac(row.sold, row.capacity)}<br/>{row.checkedIn} đã kiểm</>,
    <>{row.assignedStaff} nhân viên{row.alerts.map((alert) => <p className="manager-alert" key={alert}>{alert}</p>)}</>,
    <div className="manager-actions"><Button variant="secondary" onClick={() => onCheck(row.id)}>Lượt kiểm vé</Button>
      {onEdit && !['CANCELLED', 'COMPLETED'].includes(row.status) && row.start > vnNow() && <Button variant="secondary" onClick={() => onEdit(row)}>Sửa / dời giờ</Button>}
      {onStatus && row.status === 'SCHEDULED' && <Button variant="secondary" onClick={() => onStatus(row, 'OPEN_FOR_SALE')}>Mở bán</Button>}
      {onStatus && row.status === 'OPEN_FOR_SALE' && <Button variant="danger" onClick={() => onStatus(row, 'CANCELLED')}>Hủy suất</Button>}</div>,
  ]}/>
}

// ---- Timeline trong một ngày: hàng = phòng (hoặc nhân viên), khối = suất (hoặc ca). Giờ tính theo phút kể từ 00:00 của ngày. ----
const SNAP = 5
const minutesOf = (day, value) => (Date.parse(`${value.slice(0, 16)}:00Z`) - Date.parse(`${day}T00:00:00Z`)) / 60000
const stampOf = (day, minutes) => new Date(Date.parse(`${day}T00:00:00Z`) + minutes * 60000).toISOString().slice(0, 16)
const clockOf = (minutes) => { const m = ((minutes % 1440) + 1440) % 1440; return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}` }
const lengthOf = (minutes) => [Math.floor(minutes / 60) && `${Math.floor(minutes / 60)} giờ`, minutes % 60 && `${minutes % 60} phút`].filter(Boolean).join(' ')
const vnNow = () => new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date()).replace(' ', 'T')
/** Phút "bây giờ" so với ngày đang xem: ngày đã qua = +∞ (không còn chỗ trống), ngày tới = −∞. */
const nowOn = (day) => { const now = vnNow(); return now.slice(0, 10) === day ? minutesOf(day, now) : now.slice(0, 10) > day ? Infinity : -Infinity }

function DayTimeline({ lanes, items, from, to, now, buffer = 0, onCreate, onOpen, onMove, createLabel = 'Tạo suất' }) {
  const dragRef = useRef(null)
  const skipClick = useRef(false)
  const [drag, setDrag] = useState(null)
  const total = to - from
  const at = (minutes) => `${(100 * (minutes - from)) / total}%`
  const width = (minutes) => `${(100 * minutes) / total}%`
  const hours = []
  for (let hour = from; hour <= to; hour += 60) hours.push(hour)
  const free = (lane) => {
    const busy = items.filter((item) => item.lane === lane.id).map((item) => [item.start - buffer, item.end + buffer]).sort((a, b) => a[0] - b[0])
    const slots = []
    let cursor = Math.max(from, Math.ceil((now + 1) / SNAP) * SNAP)
    for (const [start, end] of busy) { if (start - cursor >= SNAP) slots.push([cursor, start]); cursor = Math.max(cursor, end) }
    if (to - cursor >= SNAP) slots.push([cursor, to])
    return slots
  }
  const begin = (event, item) => {
    skipClick.current = false
    if (!item.movable || event.button !== 0) return
    const track = event.currentTarget.parentElement
    dragRef.current = { item, x: event.clientX, y: event.clientY, perMinute: track.getBoundingClientRect().width / total,
      rowHeight: track.parentElement.offsetHeight, origin: lanes.findIndex((lane) => lane.id === item.lane), shift: 0, lane: item.lane, moved: false }
    event.currentTarget.setPointerCapture(event.pointerId)
  }
  const move = (event) => {
    const d = dragRef.current
    if (!d) return
    const dx = event.clientX - d.x, dy = event.clientY - d.y
    if (!d.moved && Math.abs(dx) < 4 && Math.abs(dy) < 4) return
    d.moved = true
    d.shift = Math.round(dx / d.perMinute / SNAP) * SNAP
    const wanted = Math.min(lanes.length - 1, Math.max(0, d.origin + Math.round(dy / d.rowHeight)))
    const target = d.item.laneLocked || lanes[wanted].closed ? d.origin : wanted
    d.lane = lanes[target].id
    setDrag({ id: d.item.id, dx: d.shift * d.perMinute, dy: (target - d.origin) * d.rowHeight, start: d.item.start + d.shift, lane: lanes[target] })
  }
  const end = () => {
    const d = dragRef.current
    dragRef.current = null
    if (!d?.moved) return
    skipClick.current = true
    if (!d.shift && d.lane === d.item.lane) { setDrag(null); return }
    setDrag((current) => current && { ...current, saving: true })
    Promise.resolve(onMove(d.item, d.lane, d.item.start + d.shift)).finally(() => setDrag(null))
  }
  const cancel = () => { dragRef.current = null; setDrag(null) }
  const createAt = (event, lane, [start, stop]) => {
    const track = event.currentTarget.parentElement.getBoundingClientRect()
    const clicked = from + Math.ceil(((event.clientX - track.left) / track.width) * total / SNAP) * SNAP
    onCreate(lane.id, Math.min(Math.max(start, clicked), stop - SNAP), stop)
  }
  return <div className="manager-timeline" style={{ '--timeline-hours': total / 60 }}>
    <div className="manager-timeline-lane manager-timeline-head" aria-hidden="true"><span/>
      <div className="manager-timeline-axis">{hours.map((hour) => <span key={hour} style={{ left: at(hour) }}>{clockOf(hour)}</span>)}</div></div>
    {lanes.map((lane) => <div className={`manager-timeline-lane${lane.kind ? ` is-${lane.kind}` : ''}`} key={lane.id}>
      <div className="manager-timeline-name"><strong>{lane.name}</strong>{lane.note && <small>{lane.note}</small>}</div>
      <div className={`manager-timeline-track${lane.closed ? ' is-closed' : ''}`}>
        {now > from && <i className="manager-timeline-past" style={{ width: width(Math.min(now, to) - from) }}/>}
        {!lane.closed && free(lane).map((slot) => <button type="button" key={slot[0]} className="manager-timeline-free"
          style={{ left: at(slot[0]), width: width(slot[1] - slot[0]) }} onClick={(event) => createAt(event, lane, slot)}
          title={`${lane.name}: trống ${clockOf(slot[0])}–${clockOf(slot[1])}. Bấm để ${createLabel.toLowerCase()}`}
          aria-label={`${lane.name}, trống ${clockOf(slot[0])} đến ${clockOf(slot[1])}, ${createLabel.toLowerCase()}`}>
          {slot[1] - slot[0] >= 45 && <span>Trống {clockOf(slot[0])}–{clockOf(slot[1])}<small>{lengthOf(slot[1] - slot[0])}</small></span>}
        </button>)}
        {items.filter((item) => item.lane === lane.id).map((item) => {
          const moving = drag?.id === item.id
          return <Fragment key={item.id}>
            {buffer > 0 && <i className="manager-timeline-buffer" style={{ left: at(item.end), width: width(buffer) }}/>}
            <button type="button" className={`manager-timeline-item is-${item.tone}${item.movable ? ' is-movable' : ''}${moving ? ' is-dragging' : ''}${moving && drag.saving ? ' is-saving' : ''}`}
              style={{ left: at(item.start), width: width(item.end - item.start), transform: moving ? `translate(${drag.dx}px, ${drag.dy}px)` : undefined }}
              onPointerDown={(event) => begin(event, item)} onPointerMove={move} onPointerUp={end} onPointerCancel={cancel}
              onClick={() => { if (skipClick.current) { skipClick.current = false; return } onOpen(item) }}
              title={`${item.title} · ${clockOf(item.start)}–${clockOf(item.end)}${item.detail ? ` · ${item.detail}` : ''}${item.movable ? ' · Kéo để dời' : ''}`}>
              <strong>{item.title}</strong>
              <span>{moving ? `→ ${clockOf(drag.start)} · ${drag.lane.name}` : `${clockOf(item.start)}–${clockOf(item.end)}`}</span>
              {item.detail && <small>{item.detail}</small>}
            </button>
          </Fragment>
        })}
        {now >= from && now <= to && <i className="manager-timeline-now" style={{ left: at(now) }} title={`Bây giờ ${clockOf(now)}`}/>}
      </div>
    </div>)}
  </div>
}

function ShowtimeEditor({ row, options, onClose, onSaved, onStatus, onCheck }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const booked = row.sold > 0
  const editable = ['SCHEDULED', 'OPEN_FOR_SALE'].includes(row.status) && row.start > vnNow()
  const movies = options?.movies || []
  const rooms = (options?.rooms || []).filter((room) => room.status === 'ACTIVE' || room.id === row.roomId)
  const submit = async (event) => {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const start = data.get('startTime'), price = data.get('basePrice'), format = data.get('format')
    // Ô bị khóa (suất đã có vé) không nằm trong FormData: giữ giá trị cũ. Giá/định dạng không đổi thì gửi null để máy chủ giữ bảng giá hiện tại.
    const body = {
      movieId: Number(data.get('movieId') || row.movieId), auditoriumId: Number(data.get('auditoriumId') || row.roomId),
      startTime: start.length === 16 ? `${start}:00` : start,
      basePrice: price == null || price === '' || Number(price) === Number(row.basePrice) ? null : Number(price),
      format: !format || format === row.format ? null : format, reason: data.get('reason') || null,
    }
    setBusy(true); setError('')
    try { onSaved(await change(`${management}/showtimes/${row.id}`, body, 'PUT')) }
    catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  return <section className="staff-result manager-showtime-editor">
    <div className="manager-section-heading"><div><h3>{row.film}</h3>
      <p>{row.room} · {fmt(row.start)} – {row.end.slice(11, 16)} · {text(row.status)} · {row.sold}/{row.capacity} vé</p></div>
      <Button variant="secondary" onClick={onClose}>Đóng</Button></div>
    {error && <p className="form-alert" role="alert">{error}</p>}
    {editable ? <form onSubmit={submit}>
      {booked && <p className="manager-alert">Suất đã có {row.sold} vé: chỉ dời được giờ trong cùng phòng và phải ghi lý do. Khách đã đặt nhận thông báo đổi giờ.</p>}
      {row.proposedStart && <p role="status">Giờ mới theo vị trí vừa kéo: {fmt(row.proposedStart)}. Kiểm tra rồi bấm “Lưu thay đổi”.</p>}
      <div className="staff-fields">
        <Field label="Phim"><select name="movieId" defaultValue={row.movieId} disabled={booked} required>
          {!movies.some((movie) => movie.id === row.movieId) && <option value={row.movieId}>{row.film}</option>}
          {movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title} · {movie.durationMinutes} phút</option>)}</select></Field>
        <Field label="Phòng chiếu"><select name="auditoriumId" defaultValue={row.roomId} disabled={booked} required>
          {rooms.map((room) => <option key={room.id} value={room.id}>{room.name}</option>)}</select></Field>
        <Field label="Bắt đầu chiếu"><input type="datetime-local" name="startTime" required defaultValue={(row.proposedStart || row.start).slice(0, 16)}/></Field>
        <Field label="Định dạng"><select name="format" defaultValue={row.format || '2D'} disabled={booked}><option value="2D">2D</option><option value="3D">3D</option></select></Field>
        <Field label="Giá ghế thường"><input type="number" name="basePrice" min="0" step="1000" defaultValue={row.basePrice ?? ''} disabled={booked}/></Field>
      </div>
      {booked ? <Reason label="Lý do dời giờ (lưu vào nhật ký vận hành)"/>
        : <p>Giữ nguyên giá thì suất giữ bảng giá hiện tại; nhập giá mới hoặc đổi phòng thì giá từng loại ghế được tính lại như khi tạo suất. Hệ thống tự kiểm tra trùng phòng và 15 phút dọn phòng.</p>}
      <div className="manager-actions"><Button type="submit" busy={busy}>Lưu thay đổi</Button>
        {row.status === 'SCHEDULED' && <Button variant="secondary" onClick={() => onStatus(row, 'OPEN_FOR_SALE')}>Mở bán</Button>}
        {row.status === 'OPEN_FOR_SALE' && <Button variant="danger" onClick={() => onStatus(row, 'CANCELLED')}>Hủy suất</Button>}
        <Button variant="secondary" onClick={() => onCheck(row.id)}>Lượt kiểm vé</Button></div>
    </form> : <>
      <p>Suất đã bắt đầu, đã hủy hoặc đã hoàn tất nên không sửa được.</p>
      <Button variant="secondary" onClick={() => onCheck(row.id)}>Lượt kiểm vé</Button>
    </>}
  </section>
}

function Schedule({ initialDate, open, cinemaId }) {
  const [day, setDay] = useState(initialDate)
  const [from, setFrom] = useState(initialDate)
  const timetable = useData(apiUrl(`${management}/schedule`, { from }))
  const daily = useData(apiUrl(`${management}/schedule`, { from: day }))
  const options = useData(`${management}/schedule/options`)
  const [draft, setDraft] = useState(null)
  const [editing, setEditing] = useState(null)
  const [notice, setNotice] = useState(null)
  const [createError, setCreateError] = useState('')
  const [createBusy, setCreateBusy] = useState(false)
  const [quote, setQuote] = useState(null)
  const panel = useRef(null)
  useEffect(() => { if (draft || editing) panel.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' }) }, [draft, editing])
  const reload = () => { timetable.reload(); daily.reload() }
  // Gợi ý giá ghế thường từ bảng giá chung (ngày thường/cuối tuần/lễ, suất sáng/khuya, 2D/3D); Quản lý vẫn sửa được.
  const fillQuote = async (event) => {
    const form = event.currentTarget.form
    const startTime = form.elements.startTime.value
    if (!startTime) { form.elements.startTime.reportValidity(); return }
    setCreateError('')
    try {
      const result = await request(apiUrl('/api/manager/pricing/quote', { startTime: startTime.length === 16 ? `${startTime}:00` : startTime, format: form.elements.format.value }))
      form.elements.basePrice.value = result.standardPrice
      setQuote(result)
    } catch (error) { setCreateError(error.message) }
  }
  const createShowtime = async (event) => {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const basePrice = Number(data.get('basePrice'))
    const body = {
      movieId: Number(data.get('movieId')), cinemaId, auditoriumId: Number(data.get('auditoriumId')),
      startTime: data.get('startTime'), basePrice, format: data.get('format') || '2D',
      // Máy chủ tính lại theo cùng công thức: giá ghế thường × số ô + phụ thu loại ghế.
      prices: (options.data?.seatTypes || []).map((type) => ({ seatTypeId: type.id, price: Math.max(0, basePrice * Math.max(1, Number(type.seatSpan) || 1) + Number(type.surcharge || 0)) })),
    }
    setCreateBusy(true); setCreateError('')
    try {
      const created = await change(`${management}/showtimes`, body)
      setQuote(null); setDraft(null); reload()
      setNotice({ message: `Đã tạo suất “${created.movieTitle}” lúc ${created.startTime.slice(11, 16)} · ${created.auditoriumName}. Bấm vào suất rồi chọn “Mở bán” khi sẵn sàng.` })
    } catch (error) { setCreateError(error.message) } finally { setCreateBusy(false) }
  }
  const setStatus = async (row, status) => {
    const question = status === 'CANCELLED'
      ? `Hủy suất ${row.film} lúc ${fmt(row.start)}? Mọi vé đã bán được hoàn 100% và khách nhận thông báo. Không thể hoàn tác.`
      : `Bạn có chắc muốn mở bán suất ${row.film} lúc ${fmt(row.start)}?`
    if (!window.confirm(question)) return
    try { await change(`${management}/showtimes/${row.id}/status`, { status }, 'PATCH'); setEditing(null); reload() }
    catch (error) { window.alert(error.message) }
  }
  const startCreate = (roomId = '', start = '') => { setEditing(null); setQuote(null); setCreateError(''); setDraft({ key: Date.now(), roomId, start }) }
  const startEdit = (row) => { setDraft(null); setEditing(row) }
  const saved = (result, row) => {
    setEditing(null); reload()
    setNotice({ message: `Đã lưu suất “${result.movieTitle}”: ${fmt(result.startTime)} · ${result.auditoriumName}.${row.sold > 0 ? ' Khách đã đặt vé nhận thông báo đổi giờ.' : ''}` })
  }
  const moveTo = async (item, roomId, minute) => {
    const row = item.row
    const startTime = `${stampOf(day, minute)}:00`
    // Suất đã có vé: cần lý do nên mở biểu mẫu với giờ mới thay vì lưu ngay.
    if (row.sold > 0) { startEdit({ ...row, proposedStart: startTime }); return }
    try {
      const result = await change(`${management}/showtimes/${row.id}`, { movieId: row.movieId, auditoriumId: roomId, startTime }, 'PUT')
      saved(result, row)
    } catch (error) { setNotice({ error: `Không dời được “${row.film}”: ${error.message}` }) }
  }
  const rooms = options.data?.rooms || []
  const today = vnNow()
  const shows = (daily.data || []).filter((row) => row.start.slice(0, 10) === day && row.status !== 'CANCELLED')
  const items = shows.map((row) => ({
    id: row.id, row, lane: row.roomId, start: minutesOf(day, row.start), end: minutesOf(day, row.end), title: row.film,
    detail: `${text(row.status)} · ${row.sold}/${row.capacity} vé${row.format === '3D' ? ' · 3D' : ''}`,
    tone: row.end <= today || !['SCHEDULED', 'OPEN_FOR_SALE'].includes(row.status) ? 'done' : row.status === 'OPEN_FOR_SALE' ? 'open' : 'scheduled',
    movable: ['SCHEDULED', 'OPEN_FOR_SALE'].includes(row.status) && row.start > today, laneLocked: row.sold > 0,
  }))
  const axisFrom = Math.min(8 * 60, ...items.map((item) => Math.floor(item.start / 60) * 60))
  const axisTo = Math.min(30 * 60, Math.max(24 * 60, ...items.map((item) => Math.ceil(item.end / 60) * 60)))
  const cancelled = (daily.data || []).filter((row) => row.start.slice(0, 10) === day && row.status === 'CANCELLED').length
  return <>
    <section className="staff-card">
      <div className="manager-section-heading"><div><h2>Lịch chiếu theo ngày</h2>
        <p>Quản lý tự tạo, sửa và sắp xếp suất của rạp, không cần gửi Admin duyệt. Phim do Admin đưa lên hệ thống.</p></div>
        <Button onClick={() => draft ? setDraft(null) : startCreate()}>{draft ? 'Đóng biểu mẫu' : 'Tạo suất chiếu'}</Button></div>
      <div className="staff-fields"><Day name="Ngày xem" value={day} onChange={(value) => { setDay(value); setEditing(null) }}/></div>
      <p className="manager-timeline-legend"><span className="is-open">Đang bán</span><span className="is-scheduled">Đã lên lịch</span>
        <span className="is-done">Đã chiếu / hoàn tất</span><span className="is-free">Trống, bấm để tạo suất</span><span className="is-buffer">15 phút dọn phòng</span></p>
      <p>Kéo khối suất sang trái/phải để dời giờ (bước 5 phút), kéo lên/xuống để đổi phòng. Suất đã có vé chỉ dời được giờ trong cùng phòng và cần ghi lý do.{cancelled ? ` Ngày này có ${cancelled} suất đã hủy (xem bảng 7 ngày bên dưới).` : ''}</p>
      {notice?.message && <p className="manager-approval-result" role="status"><Icon name="check" size={18}/>{notice.message}</p>}
      {notice?.error && <p className="form-alert" role="alert">{notice.error}</p>}
      {options.error && <p className="form-alert" role="alert">{options.error}</p>}
      {daily.error && <p className="form-alert" role="alert">{daily.error}</p>}
      {!options.data || !daily.data ? <Loading/> : !rooms.length ? <p>Rạp chưa có phòng chiếu.</p>
        : <DayTimeline lanes={rooms.map((room) => ({ id: room.id, name: room.name, closed: room.status !== 'ACTIVE',
            note: room.status === 'ACTIVE' ? `${room.available} ghế` : text(room.status) }))}
          items={items} from={axisFrom} to={axisTo} now={nowOn(day)} buffer={15}
          onCreate={(roomId, minute) => startCreate(roomId, stampOf(day, minute))}
          onOpen={(item) => startEdit(item.row)} onMove={moveTo}/>}
      <div ref={panel}>
        {editing && <ShowtimeEditor key={`${editing.id}-${editing.proposedStart || ''}`} row={editing} options={options.data}
          onClose={() => setEditing(null)} onSaved={(result) => saved(result, editing)} onStatus={setStatus} onCheck={(id) => open('checks', id)}/>}
        {draft && <section className="staff-result">
          <h3>Suất chiếu mới</h3>
          {createError && <p className="form-alert" role="alert">{createError}</p>}
          <form key={draft.key} onSubmit={createShowtime}>
            <div className="staff-fields">
              <Field label="Phim"><select name="movieId" required defaultValue=""><option value="">Chọn phim</option>
                {options.data?.movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title} · {movie.durationMinutes} phút</option>)}</select></Field>
              <Field label="Phòng chiếu"><select name="auditoriumId" required defaultValue={draft.roomId}><option value="">Chọn phòng đang hoạt động</option>
                {rooms.filter((room) => room.status === 'ACTIVE').map((room) => <option key={room.id} value={room.id}>{room.name} · {room.available} ghế</option>)}</select></Field>
              <Field label="Bắt đầu chiếu"><input type="datetime-local" name="startTime" required defaultValue={draft.start} onChange={() => setQuote(null)}/></Field>
              <Field label="Định dạng"><select name="format" defaultValue="2D" onChange={() => setQuote(null)}><option value="2D">2D</option><option value="3D">3D</option></select></Field>
              <Field label="Giá ghế thường"><input type="number" name="basePrice" min="0" step="1000" required/></Field>
            </div>
            <p>Giá từng loại ghế = giá ghế thường × số ô ghế + phụ thu của loại ghế (ghế đôi tính cả cặp). Hệ thống tự kiểm tra trùng phòng và thời gian dọn.</p>
            <Button type="button" variant="secondary" onClick={fillQuote}>Tính theo bảng giá</Button>
            {quote && <ul className="manager-price-rules">{quote.rules.map((rule) => <li key={rule}>{rule}</li>)}
              <li>Dự kiến: {(options.data?.seatTypes || []).map((type) => `${type.name} ${money(Number(quote.standardPrice) * Math.max(1, Number(type.seatSpan) || 1) + Number(type.surcharge || 0))}`).join(' · ')}</li></ul>}
            {!options.data?.movies.length && options.data && <p>Chưa có phim đủ điều kiện để tạo suất.</p>}
            <Button type="submit" busy={createBusy} disabled={!options.data?.movies.length || !rooms.some((room) => room.status === 'ACTIVE')}>Lưu suất chiếu</Button>
          </form>
        </section>}
      </div>
    </section>
    <section className="staff-card">
      <h2>Lịch chiếu 7 ngày</h2>
      <Day name="Ngày bắt đầu" value={from} onChange={setFrom}/>
      <Result resource={timetable}>{(rows) => <Screenings rows={rows} onCheck={(id) => open('checks', id)} onStatus={setStatus}
        onEdit={(row) => { setDay(row.start.slice(0, 10)); startEdit(row) }}/>}</Result>
    </section>
  </>
}

function Checks({ initial }) {
  const [showtime, setShowtime] = useState(initial || '')
  const [code, setCode] = useState('')
  const [filters, setFilters] = useState({ showtime })
  const result = useData(apiUrl(`${management}/checks`, filters))
  return <section className="staff-card"><h2>Lượt kiểm vé</h2>
    <form className="staff-fields" onSubmit={(event) => {
      event.preventDefault(); setFilters({ showtime, code: code.trim() })
    }}>
      <Field label="ID suất chiếu (tùy chọn)"><input type="number" min="1" value={showtime} onChange={(event) => setShowtime(event.target.value)}/></Field>
      <Field label="Mã đơn hoặc mã vé"><input maxLength={50} value={code} onChange={(event) => setCode(event.target.value)}/></Field>
      <Button type="submit">Tra cứu</Button>
    </form>
    <Result resource={result}>{(rows) => <Table columns={['Mã vé', 'Mã đơn', 'Ghế', 'Nhân viên', 'Thời điểm']} rows={rows}
      render={(r) => [<>{r.code}{r.demo && <small> · Mô phỏng</small>}</>, r.orderCode, r.seat, r.staff || '—', fmt(r.checkedAt)]}/>}</Result>
  </section>
}

const SHIFT_TONES = { SCHEDULED: 'scheduled', IN_PROGRESS: 'open', COMPLETED: 'done', ABSENT: 'absent' }
const localStamp = (value) => value.length === 16 ? `${value}:00` : value

/** Timeline ca làm trong một ngày: hàng = nhân viên, khối = ca; hàng đầu là khung suất chiếu chưa có nhân viên phủ. */
function ShiftTimeline({ initialDate, revision, onChanged }) {
  const [day, setDay] = useState(initialDate)
  const shifts = useData(apiUrl(`${management}/shifts`, { from: day }))
  const shows = useData(apiUrl(`${management}/schedule`, { from: day }))
  const staff = useData(`${operations}/staff`)
  const [draft, setDraft] = useState(null)
  const [editing, setEditing] = useState(null)
  const [notice, setNotice] = useState(null)
  const panel = useRef(null)
  useEffect(() => { if (revision) { shifts.reload(); shows.reload() } }, [revision])
  useEffect(() => { if (draft || editing) panel.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' }) }, [draft, editing])
  const now = vnNow()
  const dayStart = `${day}T00:00`, dayEnd = stampOf(day, 1440)
  const clip = (value) => Math.min(Math.max(minutesOf(day, value), 0), 30 * 60)
  const rows = (shifts.data || []).filter((row) => row.start < dayEnd && row.end > dayStart)
  const people = new Map((staff.data || []).map((person) => [person.id, { id: person.id, name: person.name }]))
  for (const row of rows) if (!people.has(row.employeeId)) people.set(row.employeeId, { id: row.employeeId, name: row.employee, closed: true, note: 'Không còn trong danh sách' })
  for (const person of people.values()) {
    if (person.closed) continue
    const own = rows.filter((row) => row.employeeId === person.id && row.status !== 'ABSENT')
    const minutes = own.reduce((sum, row) => sum + clip(row.end) - clip(row.start), 0)
    person.note = own.length ? `${own.length} ca · ${lengthOf(minutes)}` : 'Chưa có ca'
  }
  // Suất có cảnh báo "chưa có nhân viên phủ" (cùng quy tắc với máy chủ), gộp các suất chồng giờ thành một khung.
  const uncovered = (shows.data || []).filter((row) => row.start.slice(0, 10) === day && row.status !== 'CANCELLED'
    && row.alerts.some((alert) => alert.startsWith('Chưa có nhân viên')))
    .map((row) => ({ start: minutesOf(day, row.start) - 15, end: minutesOf(day, row.end), film: row.film })).sort((a, b) => a.start - b.start)
  const needs = []
  for (const show of uncovered) {
    const last = needs.at(-1)
    if (last && show.start <= last.end) { last.end = Math.max(last.end, show.end); last.films.push(show.film) }
    else needs.push({ start: show.start, end: show.end, films: [show.film] })
  }
  const items = [
    ...needs.map((need, index) => ({ id: `need-${index}`, lane: 'need', start: Math.max(0, need.start), end: Math.min(30 * 60, need.end), need,
      title: `${need.films.length} suất chưa có người`, detail: [...new Set(need.films)].join(', '), tone: 'need', movable: false })),
    ...rows.map((row) => ({ id: row.id, row, lane: row.employeeId, start: clip(row.start), end: clip(row.end), title: text(row.status),
      detail: row.status === 'ABSENT' ? row.note || 'Vắng mặt' : Number(row.totalRevenue) ? `Doanh thu quầy ${money(row.totalRevenue)}` : lengthOf(minutesOf(day, row.end) - minutesOf(day, row.start)),
      tone: SHIFT_TONES[row.status] || 'alert', movable: row.status === 'SCHEDULED' && row.start > now })),
  ]
  const lanes = [{ id: 'need', name: 'Suất cần người', kind: 'need', closed: true, note: needs.length ? `${uncovered.length} suất` : 'Đã phủ đủ' }, ...people.values()]
  const axisFrom = Math.min(7 * 60, ...items.map((item) => Math.floor(item.start / 60) * 60))
  const axisTo = Math.min(30 * 60, Math.max(24 * 60, ...items.map((item) => Math.ceil(item.end / 60) * 60)))
  const startAssign = (staffId, start, end) => { setEditing(null); setDraft({ key: Date.now(), staffId, start, end }) }
  const done = (message) => { setDraft(null); setEditing(null); setNotice({ message }); onChanged() }
  const assign = async (event) => {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    try {
      const created = await change(`${operations}/shifts`, { staffId: Number(data.get('staffId')), start: localStamp(data.get('start')), end: localStamp(data.get('end')) })
      done(`Đã phân ca cho ${created.employee}: ${fmt(created.start)} – ${fmt(created.end)}.`)
    } catch (error) { setNotice({ error: error.message }) }
  }
  const save = async (event) => {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    try {
      const moved = await change(`${management}/shifts/${editing.row.id}`, { start: localStamp(data.get('start')), end: localStamp(data.get('end')),
        reason: data.get('reason'), staffId: Number(data.get('staffId')) }, 'PUT')
      done(`Đã lưu ca của ${moved.employee}: ${fmt(moved.start)} – ${fmt(moved.end)}.`)
    } catch (error) { setNotice({ error: error.message }) }
  }
  const markAbsent = async (row) => {
    const reason = window.prompt(`Ghi nhận lý do vắng ca của ${row.employee}:`, 'Không xác nhận bắt đầu ca')
    if (!reason?.trim()) return
    try { await change(`${management}/shifts/${row.id}/absence`, { reason: reason.trim() }); done(`Đã ghi nhận ${row.employee} vắng ca.`) }
    catch (error) { setNotice({ error: error.message }) }
  }
  const current = editing?.row
  const activeStaff = staff.data || []
  return <section className="staff-card">
    <div className="manager-section-heading"><div><h2>Phân ca theo ngày</h2>
      <p>Mỗi hàng là một nhân viên của rạp. Bấm vào khoảng trống để phân ca, kéo ca để dời giờ hoặc giao cho người khác.</p></div>
      <Button onClick={() => draft ? setDraft(null) : startAssign('', `${day}T08:00`, `${day}T12:00`)}>{draft ? 'Đóng biểu mẫu' : 'Phân ca mới'}</Button></div>
    <div className="staff-fields"><Day name="Ngày xem" value={day} onChange={(value) => { setDay(value); setEditing(null); setDraft(null) }}/></div>
    <p className="manager-timeline-legend"><span className="is-scheduled">Đã lên lịch</span><span className="is-open">Đang trong ca</span>
      <span className="is-alert">Cần xử lý</span><span className="is-done">Hoàn tất</span><span className="is-absent">Vắng</span>
      <span className="is-free">Trống, bấm để phân ca</span><span className="is-need">Suất chưa có người</span></p>
    <p>Kéo ca sang trái/phải để dời giờ, kéo lên/xuống để giao cho nhân viên khác, rồi ghi lý do và bấm “Lưu ca”. Chỉ điều chỉnh được ca chưa bắt đầu. Bấm khung đỏ ở hàng “Suất cần người” để phân ca phủ các suất đó.</p>
    {notice?.message && <p className="manager-approval-result" role="status"><Icon name="check" size={18}/>{notice.message}</p>}
    {notice?.error && <p className="form-alert" role="alert">{notice.error}</p>}
    {[shifts, shows, staff].map((resource, index) => resource.error && <p key={index} className="form-alert" role="alert">{resource.error}</p>)}
    {!shifts.data || !shows.data || !staff.data ? <Loading/>
      : <DayTimeline lanes={lanes} items={items} from={axisFrom} to={axisTo} now={nowOn(day)} createLabel="Phân ca"
        onCreate={(staffId, minute, stop) => startAssign(staffId, stampOf(day, minute), stampOf(day, Math.min(minute + 4 * 60, stop)))}
        onOpen={(item) => item.need ? startAssign('', stampOf(day, Math.max(item.need.start, 0)), stampOf(day, item.need.end)) : (setDraft(null), setEditing({ row: item.row }))}
        onMove={(item, staffId, minute) => {
          const length = minutesOf(day, item.row.end) - minutesOf(day, item.row.start)
          setDraft(null)
          setEditing({ row: item.row, staffId, start: stampOf(day, minute), end: stampOf(day, minute + length), dragged: true })
        }}/>}
    <div ref={panel}>
      {draft && <section className="staff-result">
        <h3>Phân ca mới</h3>
        <form key={draft.key} className="manager-action-form" onSubmit={assign}>
          <div className="staff-fields">
            <Field label="Nhân viên"><select name="staffId" required defaultValue={draft.staffId}><option value="">Chọn nhân viên</option>
              {activeStaff.map((person) => <option key={person.id} value={person.id}>{person.name}</option>)}</select></Field>
            <Field label="Bắt đầu"><input type="datetime-local" name="start" required defaultValue={draft.start}/></Field>
            <Field label="Kết thúc"><input type="datetime-local" name="end" required defaultValue={draft.end}/></Field>
          </div>
          <p>Ca tối đa 24 giờ; hệ thống chặn ca trùng giờ của cùng một nhân viên.</p>
          <Button type="submit">Phân ca</Button>
        </form>
      </section>}
      {current && <section className="staff-result manager-showtime-editor">
        <div className="manager-section-heading"><div><h3>Ca của {current.employee}</h3>
          <p>{fmt(current.start)} – {fmt(current.end)} · {text(current.status)}{current.actualStart ? ` · Vào ca ${fmt(current.actualStart)}` : ''}</p></div>
          <Button variant="secondary" onClick={() => setEditing(null)}>Đóng</Button></div>
        {current.status === 'SCHEDULED' && current.start > now ? <form key={`${current.id}-${editing.start || ''}-${editing.staffId || ''}`} className="manager-action-form" onSubmit={save}>
          {editing.dragged && <p role="status">Vị trí mới theo thao tác kéo. Kiểm tra, ghi lý do rồi bấm “Lưu ca”.</p>}
          <div className="staff-fields">
            <Field label="Nhân viên"><select name="staffId" required defaultValue={editing.staffId ?? current.employeeId}>
              {!activeStaff.some((person) => person.id === current.employeeId) && <option value={current.employeeId}>{current.employee}</option>}
              {activeStaff.map((person) => <option key={person.id} value={person.id}>{person.name}</option>)}</select></Field>
            <Field label="Bắt đầu"><input type="datetime-local" name="start" required defaultValue={(editing.start || current.start).slice(0, 16)}/></Field>
            <Field label="Kết thúc"><input type="datetime-local" name="end" required defaultValue={(editing.end || current.end).slice(0, 16)}/></Field>
          </div>
          <Reason/>
          <Button type="submit">Lưu ca</Button>
        </form> : <>
          <p>Ca đã bắt đầu hoặc đã kết thúc nên không điều chỉnh được. Chốt tiền ở tab “Chốt tiền quầy”.</p>
          {current.status === 'MISSED_CONFIRMATION' && <Button variant="secondary" onClick={() => markAbsent(current)}>Ghi nhận vắng</Button>}
        </>}
      </section>}
    </div>
  </section>
}

function Shifts({ initialDate, cash = false }) {
  const [from, setFrom] = useState(initialDate)
  const result = useData(apiUrl(`${management}/shifts`, { from }))
  const employees = useData(cash ? null : `${operations}/staff`)
  const screen = useData(cash ? null : apiUrl(`${management}/schedule`, { from }))
  const [selected, choose] = useState(null)
  const current = result.data?.find((row) => row.id === selected)
  const [opening, setOpening] = useState('')
  const [actual, setActual] = useState('')
  const [revision, setRevision] = useState(0)
  const reload = () => { result.reload(); screen.reload(); setRevision((value) => value + 1) }
  const markAbsent = async (row) => {
    const reason = window.prompt(`Ghi nhận lý do vắng ca của ${row.employee}:`, 'Không xác nhận bắt đầu ca')
    if (!reason?.trim()) return
    try { await change(`${management}/shifts/${row.id}/absence`, { reason: reason.trim() }); reload() }
    catch (error) { window.alert(error.message) }
  }
  return <>{!cash && <ShiftTimeline initialDate={initialDate} revision={revision} onChanged={reload}/>}
  <section className="staff-card"><h2>{cash ? 'Đối soát và chốt tiền mặt theo ca' : 'Lịch làm 7 ngày'}</h2>
    <Day name="Ngày bắt đầu" value={from} onChange={(value) => { setFrom(value); choose(null) }}/>
    {!cash && <section className="staff-result">
      <h3>Phân ca mới</h3>
      <ActionForm label="Phân ca" action={(v) => change(`${operations}/shifts`, { ...v, staffId: Number(v.staffId) })} onDone={reload}>
        <div className="staff-fields"><Field label="Nhân viên"><select required name="staffId"><option value="">Chọn nhân viên</option>
          {employees.data?.map((employee) => <option key={employee.id} value={employee.id}>{employee.name}</option>)}</select></Field>
          <Field label="Bắt đầu"><input type="datetime-local" name="start" required/></Field>
          <Field label="Kết thúc"><input type="datetime-local" name="end" required/></Field>
        </div>
      </ActionForm>
      {employees.error && <p className="form-alert">{employees.error}</p>}
    </section>}
    {!cash && screen.data?.some((r) => r.alerts.some((a) => a.startsWith('Chưa có nhân viên'))) &&
      <p className="manager-alert">{screen.data.filter((r) => r.alerts.some((a) => a.startsWith('Chưa có nhân viên'))).length} suất chưa có nhân viên phủ đủ khung giờ.</p>}
    <Result resource={result}>{(rows) => <Table columns={cash
      ? ['Nhân viên và lịch ca', 'Giờ thực tế', 'Doanh thu đơn quầy', 'Tiền mặt dự kiến', 'Tiền mặt thực nhận', 'Bàn giao và trạng thái']
      : ['Nhân viên', 'Bắt đầu dự kiến', 'Kết thúc dự kiến', 'Trạng thái', 'Giờ thực tế', 'Doanh thu quầy', 'Bàn giao', 'Thao tác']}
      rows={rows} render={(row) => cash ? [
        <>{row.employee}<br/><small>{fmt(row.start)} – {fmt(row.end)}</small></>,
        <>{fmt(row.actualStart)} – {fmt(row.closedAt)}</>, money(row.totalRevenue), money(row.expected),
        row.actual == null ? '—' : <>{money(row.actual)}<br/><small>Chênh {money(row.difference)}</small></>,
        <>{text(row.status)}{row.confirmedBy && <p>Nhận ca: {row.confirmedBy}</p>}
          {row.handoffToEmployee && <p>Bàn giao cho: {row.handoffToEmployee}</p>}
          {row.closedBy && <p>{row.closedBy} · {fmt(row.closedAt)}{row.handoffNote || row.note ? ` · ${row.handoffNote || row.note}` : ''}</p>}
          {(row.status === 'AWAITING_HANDOFF' || row.status === 'AWAITING_CLOSE') && <Button variant="secondary" onClick={() => {
            choose(row.id); setOpening(String(row.opening)); setActual('')
          }}>Quản lý chốt ca</Button>}</>,
      ] : [row.employee, fmt(row.start), fmt(row.end), text(row.status),
        <>{fmt(row.actualStart)} – {fmt(row.closedAt)}{row.confirmedBy && <small><br/>Xác nhận: {row.confirmedBy}</small>}</>,
        money(row.totalRevenue),
        <>{row.handoffToEmployee ? `Bàn giao cho ${row.handoffToEmployee}` : row.handoffNote || '—'}{row.carryover > 0 && <p className="manager-alert">{row.carryover} sự cố còn mở từ trước ca</p>}</>,
        <div className="manager-actions">
          {row.status === 'SCHEDULED' && <Button variant="secondary" onClick={() => choose(row.id)}>Điều chỉnh ca</Button>}
          {row.status === 'MISSED_CONFIRMATION' && <Button variant="secondary" onClick={() => markAbsent(row)}>Ghi nhận vắng</Button>}
        </div>]}/>}</Result>
    {current && !cash && current.status === 'SCHEDULED' && <section className="staff-result">
      <h3>Điều chỉnh ca · {current.employee}</h3>
      <ActionForm key={current.id} label="Lưu ca" action={(v) => change(`${management}/shifts/${current.id}`, v, 'PUT')} onDone={reload}>
        <div className="staff-fields">
          <Field label="Bắt đầu mới"><input type="datetime-local" name="start" defaultValue={current.start.slice(0, 16)} required/></Field>
          <Field label="Kết thúc mới"><input type="datetime-local" name="end" defaultValue={current.end.slice(0, 16)} required/></Field>
        </div><Reason/>
      </ActionForm>
    </section>}
    {current && cash && ['AWAITING_CLOSE', 'AWAITING_HANDOFF'].includes(current.status) && <section className="staff-result">
      <h3>Chốt ca · {current.employee}</h3>
      <ActionForm key={current.id} label="Chốt ca tiền mặt" action={(v) => change(`${management}/shifts/${current.id}/close`, {
        opening: Number(v.opening), actual: Number(v.actual), note: v.reason,
      })} onDone={reload}>
        <div className="staff-fields">
          <Field label="Tiền đầu ca"><input name="opening" type="number" min="0" step="0.01" required value={opening} onChange={(event) => setOpening(event.target.value)}/></Field>
          <Field label="Tiền bàn giao thực tế"><input name="actual" type="number" min="0" step="0.01" required value={actual} onChange={(event) => setActual(event.target.value)}/></Field>
        </div>
        <p>Dự kiến {money(Number(opening) + Number(current.cashSales))}{actual && ` · Chênh lệch ${money(Number(actual) - Number(opening) - Number(current.cashSales))}`}</p>
        <Field label="Ghi chú (bắt buộc nếu lệch)"><textarea name="reason" maxLength={1000}
          required={actual !== '' && Math.abs(Number(actual) - Number(opening) - Number(current.cashSales)) > .0001}/></Field>
      </ActionForm>
    </section>}
  </section></>
}

function Inventory() {
  const stock = useData(`${management}/inventory`)
  const [served, setServed] = useState(false)
  const deliveries = useData(apiUrl(`${management}/deliveries`, { served }))
  const [item, choose] = useState(null)
  const current = stock.data?.find((row) => row.id === item)
  return <>
    <section className="staff-card"><div><h2>Sản phẩm và dịch vụ</h2><p>Danh mục và giá do Admin quản lý chung cho toàn chuỗi. Tại đây, Manager theo dõi tồn kho và tình trạng bán của rạp được giao.</p></div>
      <Result resource={stock}>{(rows) => <Table columns={['Sản phẩm toàn chuỗi', 'Loại', 'Giá chung', 'Tồn kho tại rạp', 'Đang giữ', 'Tình trạng bán', 'Thao tác']} rows={rows}
        render={(r) => [<><strong>{r.name}</strong><br/><small>{r.sku}</small></>, text(r.category), money(r.price), r.available, r.reserved, text(r.saleStatus),
          <Button variant="secondary" onClick={() => choose(r.id)}>Điều chỉnh</Button>]}/>}</Result>
      {current && <section className="staff-result"><h3>{current.name}</h3>
        <ActionForm key={current.id} label="Lưu tồn kho" action={(v) => change(`${management}/inventory/${current.id}`, {
          ...v, delta: Number(v.delta),
        }, 'PUT')} onDone={stock.reload}>
          <div className="staff-fields">
            <Field label="Thay đổi số lượng (âm để giảm)"><input name="delta" type="number" min="-100000" max="100000" defaultValue="0" required/></Field>
            <Field label="Tình trạng bán"><select name="saleStatus" defaultValue={current.saleStatus}>
              {['AVAILABLE', 'PAUSED', 'OUT_OF_STOCK'].map((value) => <option key={value} value={value}>{text(value)}</option>)}
            </select></Field>
          </div><Reason/>
        </ActionForm>
      </section>}
    </section>
    <section className="staff-card"><h2>Giao combo</h2>
      <div className="manager-actions"><Button variant={served ? 'secondary' : 'primary'} onClick={() => setServed(false)}>Đã trả tiền, chưa giao</Button>
        <Button variant={served ? 'primary' : 'secondary'} onClick={() => setServed(true)}>Lịch sử đã giao</Button></div>
      <Result resource={deliveries}>{(rows) => <Table columns={['Đơn', 'Phim', 'Combo', 'Người giao', 'Thời điểm']} rows={rows}
        render={(r) => [<>{r.code}{r.demo && <small> · Mô phỏng</small>}</>, r.film, r.products, r.staff, fmt(r.servedAt)]}/>}</Result>
    </section>
  </>
}

function Rooms() {
  const rooms = useData(`${management}/rooms`)
  const seatTypes = useData('/api/seat-types')
  const [room, selectRoom] = useState('')
  const [seat, selectSeat] = useState('')
  const currentRoom = rooms.data?.find((r) => String(r.id) === room)
  const seats = useData(room && `${management}/rooms/${room}/seats`)
  const currentSeat = seats.data?.find((s) => String(s.id) === seat)
  const impacts = useData(seat && `${management}/seats/${seat}/impact`)
  return <section className="staff-card"><h2>Phòng và ghế</h2>
    <section className="staff-result"><h3>Thêm phòng chiếu</h3>
      <p>Sơ đồ được tạo tự động theo số hàng, số cột và loại ghế mặc định. Sau đó bấm “Sơ đồ ghế” để chỉnh từng vị trí.</p>
      {seatTypes.error && <p role="alert" className="form-alert">{seatTypes.error}</p>}
      <ActionForm label="Tạo phòng" action={(values) => change(`${management}/rooms`, {
        name: values.name, rows: Number(values.rows), cols: Number(values.cols), defaultSeatTypeId: Number(values.defaultSeatTypeId),
      })} onDone={rooms.reload}>
        <div className="staff-fields">
          <Field label="Tên phòng"><input name="name" required maxLength={100}/></Field>
          <Field label="Số hàng ghế"><input name="rows" type="number" min="1" max="100" required/></Field>
          <Field label="Số cột"><input name="cols" type="number" min="1" max="100" required/></Field>
          <Field label="Loại ghế mặc định"><select name="defaultSeatTypeId" required defaultValue="">
            <option value="">Chọn loại ghế</option>{seatTypes.data?.map((type) => <option key={type.id} value={type.id}>{seatTypeLabel(type.typeName)} · {type.seatSpan} ô</option>)}
          </select></Field>
        </div>
      </ActionForm>
    </section>
    <Result resource={rooms}>{(rows) => <Table columns={['Phòng', 'Sơ đồ', 'Tình trạng', 'Khả dụng', 'Đang khóa', 'Bị hỏng', 'Thao tác']} rows={rows}
      render={(r) => [r.name, `${r.rows} × ${r.cols}`, text(r.status), r.available, r.blocked, r.broken,
        <div className="manager-actions"><Button variant="secondary" onClick={() => { selectRoom(String(r.id)); selectSeat('') }}>Mở phòng</Button>
          <a className="button button-secondary" href={`/manager-seat-layout.html?room=${r.id}`}>Sơ đồ ghế</a></div>]}/>}</Result>
    {currentRoom && <section className="staff-result"><h3>{currentRoom.name} · {text(currentRoom.status)}</h3>
      <ActionForm key={`name-${room}`} label="Đổi tên phòng" action={(v) => change(`${management}/rooms/${room}/details`, v, 'PUT')} onDone={rooms.reload}>
        <Field label="Tên phòng"><input name="name" defaultValue={currentRoom.name} maxLength={100} required/></Field>
      </ActionForm>
      {currentRoom.status !== 'INACTIVE' && <ActionForm key={room} label="Lưu tình trạng phòng"
        action={(v) => change(`${management}/rooms/${room}`, v, 'PUT')} onDone={rooms.reload}>
        <Field label="Tình trạng phòng"><select name="status" defaultValue={currentRoom.status}>
          <option value="ACTIVE">Hoạt động</option><option value="MAINTENANCE">Bảo trì</option>
        </select></Field><Reason/>
      </ActionForm>}
      <Result resource={seats}>{(rows) => <Field label="Chọn ghế để xem ảnh hưởng và cập nhật"><select value={seat}
        onChange={(event) => selectSeat(event.target.value)}><option value="">Chọn ghế</option>
        {rows.map((r) => <option key={r.id} value={r.id}>{r.label} · {text(r.status)}</option>)}</select></Field>}</Result>
    </section>}
    {currentSeat && <section className="staff-result"><h3>Ghế {currentSeat.label}</h3>
      <Result resource={impacts} empty="Không có lượt giữ hoặc vé đã bán ảnh hưởng.">{(rows) =>
        <Table columns={['Trạng thái', 'Đơn', 'Suất', 'Hạn giữ']} rows={rows} render={(r) =>
          [text(r.state), r.orderCode || 'Chưa có mã đơn', `#${r.showtimeId} · ${r.film} · ${fmt(r.start)}`, fmt(r.expiresAt)]}/>}</Result>
      <ActionForm key={seat} label="Lưu tình trạng ghế"
        action={(v) => change(`${management}/seats/${seat}`, v, 'PUT')} onDone={() => { seats.reload(); rooms.reload(); impacts.reload() }}>
        <Field label="Tình trạng ghế"><select name="status" defaultValue={currentSeat.status}>
          {['AVAILABLE', 'BLOCKED', 'BROKEN'].map((value) => <option key={value} value={value}>{text(value)}</option>)}
        </select></Field><Reason/>
        <p>Khóa lượt bán mới giữ nguyên các lượt đang giữ và vé đã phát. Chuyển sang Ghế hỏng sau khi hết lượt giữ.</p>
      </ActionForm>
    </section>}
  </section>
}

function Refunds() {
  const [found, setFound] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const lookup = async (event) => {
    event.preventDefault()
    const code = String(new FormData(event.currentTarget).get('code')).trim()
    if (!code) return
    setBusy(true); setError(''); setFound(null)
    try { setFound(await request(`${management}/orders/${encodeURIComponent(code)}`)) }
    catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  return <section className="staff-card"><h2>Hoàn tiền đơn</h2>
    <p>Tra cứu đơn của rạp theo mã để hoàn 100% khi khách khiếu nại. Khách tự hủy online theo chính sách: hoàn 100% nếu hủy trước giờ chiếu 24 tiếng, 70% nếu hủy đến trước 2 tiếng. Hủy suất chiếu sẽ tự hoàn tiền mọi vé đã bán.</p>
    <form className="manager-action-form" onSubmit={lookup}>
      <Field label="Mã đơn"><input name="code" required maxLength={50} autoComplete="off"/></Field>
      <Button type="submit" busy={busy} icon="search">Tra cứu</Button>
    </form>
    {error && <p className="form-alert" role="alert">{error}</p>}
    {found && <RefundCase key={found.orderCode + found.status} data={found} onRefunded={setFound}/>}
  </section>
}

function RefundCase({ data, onRefunded }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const refund = async (event) => {
    event.preventDefault()
    const reason = String(new FormData(event.currentTarget).get('reason')).trim()
    if (!window.confirm(`Hoàn ${money(data.total)} cho đơn ${data.orderCode}? Vé bị hủy, ghế mở bán lại và không thể hoàn tác.`)) return
    setBusy(true); setError('')
    try { onRefunded(await change(`${management}/orders/${encodeURIComponent(data.orderCode)}/refund`, { reason })) }
    catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  return <section className="staff-result">
    <h3>Đơn {data.orderCode} · {text(data.status)}</h3>
    <dl className="staff-totals">
      <dt>Khách</dt><dd>{data.customer}{data.contact && ` · ${data.contact}`}</dd>
      <dt>Kênh · thanh toán</dt><dd>{text(data.channel)} · {text(data.paymentMethod)}{data.paidAt && ` · ${fmt(data.paidAt)}`}</dd>
      {data.film && <><dt>Suất chiếu</dt><dd>{data.film} · {data.room} · {fmt(data.start)}{data.showtimeStatus === 'CANCELLED' && ' · đã hủy'}</dd></>}
      {data.seats.length > 0 && <><dt>Ghế</dt><dd>{data.seats.join(', ')}</dd></>}
      {data.products.length > 0 && <><dt>Bắp nước</dt><dd>{data.products.map((p) => `${p.quantity} × ${p.name}`).join(' · ')}{data.fnbStatus === 'SERVED' && ' · đã giao'}</dd></>}
      <dt>Tổng tiền</dt><dd>{money(data.total)}</dd>
      {data.checkedIn > 0 && <><dt>Vé đã soát</dt><dd>{data.checkedIn}</dd></>}
    </dl>
    {data.refund && <p className="manager-approval-result" role="status"><Icon name="check" size={18}/>
      Đã hoàn {money(data.refund.amount)} ({data.refund.percent}%) · {text(data.refund.kind)}{data.refund.requestedBy && ` · ${data.refund.requestedBy}`} · {fmt(data.refund.createdAt)} · {data.refund.reason}</p>}
    {data.refundable ? <form className="manager-action-form" onSubmit={refund}>
      <Field label="Lý do hoàn tiền (gửi cho khách)"><textarea name="reason" required minLength={5} maxLength={500}/></Field>
      <p>Vé bị hủy, ghế được mở bán lại, khách nhận thông báo; điểm đã dùng được trả lại.{data.paymentMethod === 'CASH_AT_COUNTER' && ' Trả lại tiền mặt cho khách tại quầy.'}</p>
      <Button type="submit" variant="danger" busy={busy}>Hoàn {money(data.total)} (100%)</Button>
      {error && <p className="form-alert" role="alert">{error}</p>}
    </form> : !data.refund && <p>{data.blockedReason}</p>}
  </section>
}

function Reports({ initialDate }) {
  const [range, setRange] = useState({ from: initialDate, to: initialDate })
  const [filters, setFilters] = useState({})
  const report = useData(apiUrl(`${management}/report`, { ...range, ...filters }))
  const choices = useData(apiUrl(`${management}/report/options`, range))
  const counterRevenue = useData(apiUrl(`${management}/report/counter-revenue`, range))
  return <section className="staff-card"><h2>Báo cáo theo rạp</h2>
    <p>Lọc theo ngày chiếu. Tiền mặt, doanh thu thực khác và thanh toán mô phỏng được tổng hợp riêng.</p>
    <div className="staff-fields">
      <Day name="Từ ngày chiếu" value={range.from} onChange={(from) => {
        setRange((value) => ({ from, to: value.to < from ? from : value.to })); setFilters({})
      }}/>
      <Day name="Đến ngày chiếu" value={range.to} onChange={(to) => { setRange({ ...range, to }); setFilters({}) }}/>
      <Field label="Phim"><select value={filters.film || ''} onChange={(event) => setFilters({ ...filters, film: event.target.value })}>
        <option value="">Tất cả phim</option>{choices.data?.films.map((movie) => <option key={movie.id} value={movie.id}>{movie.name}</option>)}
      </select></Field>
      <Field label="Phòng"><select value={filters.room || ''} onChange={(event) => setFilters({ ...filters, room: event.target.value })}>
        <option value="">Tất cả phòng</option>{choices.data?.rooms.map((room) => <option key={room.id} value={room.id}>{room.name}</option>)}
      </select></Field>
      <Field label="Ca làm"><select value={filters.shift || ''} onChange={(event) => setFilters({ ...filters, shift: event.target.value })}>
        <option value="">Tất cả ca</option>{choices.data?.shifts.map((shift) => <option key={shift.id} value={shift.id}>{shift.name}</option>)}
      </select></Field>
      <Field label="Kênh bán"><select value={filters.channel || ''} onChange={(event) => setFilters({ ...filters, channel: event.target.value })}>
        <option value="">Tất cả kênh</option><option value="ONLINE_APP">Online</option><option value="POS_COUNTER">Quầy</option>
      </select></Field>
    </div>
    {choices.error && <p className="form-alert" role="alert">{choices.error}</p>}
    <Result resource={report}>{(data) => <>
      <dl className="staff-totals">
        <dt>Vé đã bán trong bộ lọc</dt><dd>{data.tickets}</dd><dt>Vé đã kiểm</dt><dd>{data.checkedIn}</dd>
        <dt>Tỷ lệ lấp đầy</dt><dd>{data.occupancyPercent}% ({data.tickets}/{data.capacity})</dd>
        <dt>Tiền mặt</dt><dd>{money(data.cash)}</dd><dt>Doanh thu thực khác</dt><dd>{money(data.otherRevenue)}</dd>
        <dt>Thanh toán mô phỏng</dt><dd>{money(data.simulated)}</dd>
        <dt>Bắp nước trước giảm giá · thực</dt><dd>{money(data.comboSubtotal)}</dd>
        <dt>Bắp nước trước giảm giá · mô phỏng</dt><dd>{money(data.simulatedComboSubtotal)}</dd>
      </dl>
      <div><a className="button button-primary" href={apiUrl(`${management}/report.csv`, { ...range, ...filters })}>Xuất CSV</a></div>
      {data.rows.length ? <Table columns={['Đơn', 'Suất', 'Kênh và phương thức', 'Nhân viên', 'Vé', 'Giá trị']} rows={data.rows}
        render={(r) => [r.code, <>{r.film}<br/>{r.room} · {fmt(r.start)}</>,
          <>{text(r.channel)} · {text(r.method)}{r.simulated && <small> · Mô phỏng</small>}</>, r.staff || '—', r.tickets, money(r.amount)]}/>
        : <p>Không có đơn đã thanh toán phù hợp.</p>}
      <section className="staff-result"><h3>Hoàn tiền theo ngày hoàn</h3>
        <p>Đơn đã hoàn không còn tính vào doanh thu ở trên; phí hủy rạp giữ lại được ghi riêng.</p>
        <dl className="staff-totals"><dt>Đơn đã hoàn</dt><dd>{data.refunds.orders}</dd>
          <dt>Tiền đã hoàn</dt><dd>{money(data.refunds.refunded)}</dd><dt>Phí hủy rạp giữ lại</dt><dd>{money(data.refunds.retainedFees)}</dd></dl>
        {data.refunds.rows.length > 0 && <Table columns={['Đơn', 'Hình thức', 'Đã hoàn', 'Phí hủy', 'Lý do', 'Thời điểm']} rows={data.refunds.rows}
          render={(r) => [r.code, <>{text(r.kind)}{r.requestedBy && <small> · {r.requestedBy}</small>}</>,
            `${money(r.amount)} (${r.percent}%)`, money(r.fee), r.reason, fmt(r.createdAt)]}/>}
      </section>
    </>}</Result>
    <section className="staff-result"><h3>Doanh thu tại quầy theo nhân viên</h3>
      <p>Đơn QR chỉ được tính sau khi khách xác nhận; QR hiện dùng thanh toán mô phỏng để kiểm tra quy trình.</p>
      <Result resource={counterRevenue}>{(data) => <>
        <dl className="staff-totals"><dt>Tổng đơn tại quầy</dt><dd>{data.orders}</dd><dt>Tổng doanh thu tại quầy</dt><dd>{money(data.total)}</dd></dl>
        {data.employees.length ? <Table columns={['Nhân viên', 'Đơn đã thanh toán', 'Doanh thu']} rows={data.employees}
          render={(row) => [row.employee, row.orders, money(row.revenue)]}/>
          : <p>Chưa có đơn tại quầy đã thanh toán trong khoảng ngày này.</p>}
      </>}</Result>
    </section>
  </section>
}

function Audit({ initialDate }) {
  const [range, setRange] = useState({ from: initialDate, to: initialDate })
  const [action, setAction] = useState('')
  const logs = useData(apiUrl(`${management}/audit`, { ...range, action }))
  const describe = (detail) => {
    if (!detail) return '—'
    try {
      const values = JSON.parse(detail)
      return Object.entries(values).map(([key, value]) => {
        const names = { reason: 'Lý do', from: 'Trước', to: 'Sau', opening: 'Đầu ca', received: 'Tiền bán', actual: 'Thực nhận',
          difference: 'Chênh lệch', note: 'Ghi chú', newStart: 'Giờ mới', showtime: 'Suất', decision: 'Kết quả',
          beforeStatus: 'Trạng thái cũ', afterStatus: 'Trạng thái mới' }
        return `${names[key] || key} ${text(value)}`
      }).join(' · ')
    } catch { return detail }
  }
  return <section className="staff-card"><h2>Nhật ký vận hành</h2>
    <div className="staff-fields"><Day name="Từ ngày" value={range.from} onChange={(from) => setRange({ ...range, from })}/>
      <Day name="Đến ngày" value={range.to} onChange={(to) => setRange({ ...range, to })}/>
      <Field label="Thao tác"><select value={action} onChange={(event) => setAction(event.target.value)}><option value="">Tất cả thao tác</option>
        {['CHECK_IN', 'SERVE_COMBO', 'RESEND_TICKET', 'REPRINT_TICKET', 'ASSIGN_SHIFT', 'MOVE_SHIFT',
          'CONFIRM_SHIFT', 'HANDOFF_SHIFT', 'MARK_SHIFT_ABSENT', 'CLOSE_SHIFT',
          'STOCK_ADJUST', 'SEAT_STATUS', 'ROOM_STATUS', 'CREATE_SHOWTIME', 'UPDATE_SHOWTIME', 'SHOWTIME_STATUS'].map((id) =>
          <option value={id} key={id}>{text(id)}</option>)}</select></Field></div>
    <Result resource={logs}>{(rows) => <Table columns={['Thời điểm', 'Người thực hiện', 'Thao tác', 'Đối tượng', 'Chi tiết']} rows={rows}
      render={(r) => [fmt(r.time), r.actor, text(r.action), `${r.entity} #${r.entityId}`, describe(r.detail)]}/>}</Result>
  </section>
}

function Incidents() {
  const [open, setOpen] = useState(true)
  const incidents = useData(apiUrl(`${operations}/incidents`, { open }))
  return <section className="staff-card"><h2>Sự cố và ghi chú bàn giao</h2>
    <label className="checkbox-label"><input type="checkbox" checked={open} onChange={(event) => setOpen(event.target.checked)}/>Chỉ xem báo cáo đang mở</label>
    <Result resource={incidents}>{(rows) => <IncidentList items={rows} manager onResolved={incidents.reload}/>}</Result>
  </section>
}

function Employees({ initialDate }) {
  const employees = useData(`${management}/employees`)
  const [selected, setSelected] = useState(null)
  const [createError, setCreateError] = useState('')
  const [createBusy, setCreateBusy] = useState(false)
  const [range, setRange] = useState({ from: initialDate, to: initialDate })
  const current = employees.data?.find((employee) => employee.id === selected)
  const activity = useData(selected ? apiUrl(`${management}/employees/${selected}/activity`, range) : null)
  const create = async (event) => {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setCreateBusy(true); setCreateError('')
    try {
      await change(`${management}/employees`, Object.fromEntries(data))
      form.reset(); employees.reload()
    } catch (error) { setCreateError(error.message) } finally { setCreateBusy(false) }
  }
  const changeStatus = async (employee) => {
    const status = employee.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE'
    try { await change(`${management}/employees/${employee.id}/status`, { status }, 'PATCH'); employees.reload() }
    catch (error) { window.alert(error.message) }
  }
  return <>
    <section className="staff-card"><h2>Quản lý nhân viên của rạp</h2>
      <section className="staff-result"><h3>Thêm nhân viên</h3>
        {createError && <p role="alert" className="form-alert">{createError}</p>}
        <form onSubmit={create}>
          <div className="staff-fields">
            <Field label="Họ tên"><input name="name" maxLength={100} required/></Field>
            <Field label="Email đăng nhập"><input name="email" type="email" maxLength={120} required/></Field>
            <Field label="Số điện thoại"><input name="phone" type="tel" pattern="0[0-9]{9}" required/></Field>
            <Field label="Vị trí làm việc"><input name="position" maxLength={80} placeholder="Ví dụ: Soát vé, quầy bắp nước" required/></Field>
            <Field label="Mật khẩu khởi tạo"><input name="password" type="password" minLength={8} maxLength={72} required/></Field>
          </div>
          <Button type="submit" busy={createBusy}>Tạo tài khoản nhân viên</Button>
        </form>
      </section>
      <Result resource={employees}>{(rows) => <Table columns={['Nhân viên', 'Liên hệ', 'Vị trí', 'Tình trạng', 'Tài khoản tạo', 'Thao tác']} rows={rows}
        render={(employee) => [<><strong>{employee.name}</strong><br/><small>{employee.email}</small></>, employee.phone,
          employee.position || 'Chưa phân công', text(employee.status), fmt(employee.createdAt),
          <div className="manager-actions"><Button variant="secondary" onClick={() => setSelected(employee.id)}>Chỉnh sửa</Button>
            <Button variant="secondary" onClick={() => changeStatus(employee)}>{employee.status === 'ACTIVE' ? 'Khóa tài khoản' : 'Mở tài khoản'}</Button>
            <Button variant="secondary" onClick={() => setSelected(employee.id)}>Hoạt động</Button></div>]}/>}</Result>
      {current && <section className="staff-result"><h3>Thông tin · {current.name}</h3>
        <ActionForm key={current.id} label="Lưu thông tin" action={(v) => change(`${management}/employees/${current.id}`, v, 'PUT')} onDone={employees.reload}>
          <div className="staff-fields"><Field label="Họ tên"><input name="name" defaultValue={current.name} maxLength={100} required/></Field>
            <Field label="Số điện thoại"><input name="phone" defaultValue={current.phone} pattern="0[0-9]{9}" required/></Field>
            <Field label="Vị trí làm việc"><input name="position" defaultValue={current.position || ''} maxLength={80} required/></Field></div>
          <p>Email đăng nhập: {current.email}</p>
        </ActionForm>
        <div className="manager-section-heading"><h3>Hoạt động và giao dịch</h3>
          <div className="staff-fields manager-date-range"><Day name="Từ ngày" value={range.from} onChange={(from) => setRange({ ...range, from })}/>
            <Day name="Đến ngày" value={range.to} onChange={(to) => setRange({ ...range, to })}/></div></div>
        {activity.error && <p className="form-alert">{activity.error}</p>}
        {activity.data && <Table columns={['Thời điểm', 'Loại', 'Chi tiết', 'Mã đơn / tham chiếu', 'Số tiền']} rows={activity.data}
          render={(row) => [fmt(row.time), row.kind, text(row.details), row.reference, row.amount == null ? '—' : money(row.amount)]}/>}
        {activity.data && !activity.data.length && <p>Không có hoạt động trong khoảng ngày đã chọn.</p>}
      </section>}
    </section>
  </>
}

function MaintenanceDesk() {
  const requests = useData(`${management}/maintenance`)
  const rooms = useData(`${management}/rooms`)
  const [selected, setSelected] = useState(null)
  const current = requests.data?.find((request) => request.id === selected)
  return <section className="staff-card"><h2>Yêu cầu bảo trì</h2>
    <section className="staff-result"><h3>Tạo yêu cầu</h3>
      <ActionForm label="Gửi yêu cầu bảo trì" action={(v) => change(`${management}/maintenance`, {
        roomId: v.roomId ? Number(v.roomId) : null, description: v.description,
      })} onDone={requests.reload}>
        <div className="staff-fields"><Field label="Phòng chiếu (tùy chọn)"><select name="roomId" defaultValue="">
          <option value="">Khu vực chung</option>{rooms.data?.map((room) => <option key={room.id} value={room.id}>{room.name}</option>)}
        </select></Field><Field label="Mô tả sự cố"><textarea name="description" maxLength={1000} required placeholder="Nguyên nhân, ảnh hưởng và nội dung cần xử lý"/></Field></div>
      </ActionForm>
      {rooms.error && <p className="form-alert">{rooms.error}</p>}
    </section>
    <Result resource={requests}>{(rows) => <Table columns={['Phòng', 'Yêu cầu', 'Người tạo', 'Ngày tạo', 'Trạng thái', 'Chi phí', 'Thao tác']} rows={rows}
      render={(row) => [row.room || 'Khu vực chung', row.description, row.reporter, fmt(row.createdAt), text(row.status), money(row.cost),
        row.status === 'CLOSED' ? row.resolution || 'Đã đóng' : <Button variant="secondary" onClick={() => setSelected(row.id)}>Cập nhật</Button>]}/>}</Result>
    {current && <section className="staff-result"><h3>Cập nhật bảo trì · {current.room || 'Khu vực chung'}</h3>
      <ActionForm key={current.id} label="Lưu tiến độ" action={(v) => change(`${management}/maintenance/${current.id}`, {
        status: v.status, cost: Number(v.cost), note: v.note,
      }, 'PUT')} onDone={requests.reload}>
        <div className="staff-fields"><Field label="Trạng thái"><select name="status" defaultValue={current.status}>
          {['OPEN', 'IN_PROGRESS', 'CLOSED'].map((value) => <option key={value} value={value}>{text(value)}</option>)}
        </select></Field><Field label="Chi phí phát sinh"><input name="cost" type="number" min="0" step="1000" defaultValue={current.cost || 0} required/></Field>
          <Field label="Nguyên nhân / kết quả xử lý"><textarea name="note" maxLength={1000} defaultValue={current.resolution || ''}/></Field></div>
      </ActionForm>
    </section>}
  </section>
}

const managerSections = [
  ['Tổng quan', [['overview', 'Tổng quan rạp', 'eye']]],
  ['Nhân sự', [['employees', 'Quản lý nhân viên', 'user']]],
  ['Lịch & nội dung', [['approvals', 'Đề xuất đã gửi', 'shield'], ['propose', 'Gửi đề xuất', 'plus'], ['schedule', 'Lịch chiếu', 'calendar']]],
  ['Vận hành rạp', [['checks', 'Kiểm vé', 'ticket'], ['shifts', 'Ca làm', 'clock'], ['cash', 'Chốt tiền quầy', 'card'], ['refunds', 'Hoàn tiền đơn', 'refresh'],
    ['inventory', 'Sản phẩm và dịch vụ', 'popcorn'], ['rooms', 'Phòng và ghế', 'seat'],
    ['incidents', 'Sự cố và bàn giao', 'info'], ['maintenance', 'Bảo trì', 'edit']]],
  ['Theo dõi', [['reports', 'Báo cáo', 'download'], ['audit', 'Nhật ký', 'edit']]],
]
const managerTabs = managerSections.flatMap(([, entries]) => entries)
const activeManagerTab = () => managerTabs.find(([id]) => `#${id}` === location.hash)?.[0] || 'overview'

export function ManagerWorkspace() {
  const desk = useData(operations)
  const approvals = useData(desk.data ? '/api/manager/catalog-approvals' : null)
  const [tab, setTab] = useState(activeManagerTab)
  const [date, setDate] = useState(() => dateKey())
  const [checkShowtime, setCheckShowtime] = useState(null)
  const [menuOpen, setMenuOpen] = useState(false)
  const [logoutError, setLogoutError] = useState('')
  const [signingOut, setSigningOut] = useState(false)
  const title = managerTabs.find(([id]) => id === tab)[1]
  const pending = approvals.data?.filter((row) => ['PENDING_APPROVAL', 'DRAFT'].includes(row.status)).length || 0
  useEffect(() => {
    const sync = () => { setTab(activeManagerTab()); setCheckShowtime(null); setMenuOpen(false) }
    const close = (event) => { if (event.key === 'Escape') setMenuOpen(false) }
    window.addEventListener('popstate', sync)
    window.addEventListener('hashchange', sync)
    document.addEventListener('keydown', close)
    return () => {
      window.removeEventListener('popstate', sync)
      window.removeEventListener('hashchange', sync)
      document.removeEventListener('keydown', close)
    }
  }, [])
  useEffect(() => { document.title = `${title} · Quản lý BB Cinema` }, [title])
  const open = (id, showtime = null) => {
    if (id !== tab) {
      history.pushState(null, '', `#${id}`)
      window.scrollTo(0, 0)
    }
    setCheckShowtime(showtime)
    setTab(id)
    setMenuOpen(false)
  }
  const logout = async () => {
    setSigningOut(true)
    setLogoutError('')
    try { await api.logout(); location.assign('/login') }
    catch (error) { setLogoutError(error.message); setSigningOut(false) }
  }
  const initials = desk.data?.employee?.trim().split(/\s+/).slice(-2).map((part) => part[0]).join('').toUpperCase()
  return <div className={`manager-shell${menuOpen ? ' manager-menu-open' : ''}`}>
    <aside className="manager-sidebar" id="manager-sidebar">
      <a href="/manager/operations" className="manager-brand" aria-label="Tổng quan BB Cinema"><CinemaLogo/></a>
      <div className="manager-cinema"><Icon name="pin" size={17}/><span>{desk.data?.cinemaName || 'Rạp phụ trách'}</span></div>
      <nav aria-label="Chức năng quản lý">
        {managerSections.map(([group, entries]) => <div className="manager-nav-group" key={group}>
          <p>{group}</p>
          {entries.map(([id, name, icon]) => <a key={id} href={`#${id}`} aria-current={tab === id ? 'page' : undefined}
            onClick={(event) => { event.preventDefault(); open(id) }}>
            <Icon name={icon} size={18}/><span>{name}</span>{id === 'approvals' && pending > 0 && <b aria-label={`${pending} đề xuất chờ Admin duyệt`}>{pending}</b>}
          </a>)}
        </div>)}
      </nav>
      <button type="button" className="manager-exit" onClick={logout} disabled={signingOut}><Icon name="logout" size={18}/>Đăng xuất</button>
    </aside>
    {menuOpen && <button className="manager-backdrop" type="button" onClick={() => setMenuOpen(false)} aria-label="Đóng thanh điều hướng"/>}
    <div className="manager-main">
      <header className="manager-header">
        <button className="manager-menu-toggle" type="button" aria-label={menuOpen ? 'Đóng menu' : 'Mở menu'} aria-expanded={menuOpen}
          aria-controls="manager-sidebar" onClick={() => setMenuOpen(!menuOpen)}><Icon name={menuOpen ? 'close' : 'menu'}/></button>
        <div><p>BB Cinema / Quản lý rạp</p><h1>{title}</h1></div>
        {desk.data && <div className="manager-profile"><span aria-hidden="true">{initials}</span><div><strong>{desk.data.employee}</strong><small>Quản lý rạp</small></div></div>}
      </header>
      <main className="staff-workspace manager-workspace">
        {logoutError && <p className="form-alert" role="alert">{logoutError}</p>}
        {desk.error ? <Empty icon="lock" title={desk.error}/> : !desk.data ? <Loading/> : <>
          {tab === 'overview' && <>
            <section className="manager-welcome"><div><p>{desk.data.cinemaName}</p><h2>Vận hành rạp hôm nay</h2></div>
              <Button icon="shield" onClick={() => open('approvals')}>{pending ? `${pending} đề xuất chờ Admin duyệt` : 'Xem đề xuất đã gửi'}</Button>
            </section>
            <Overview date={date} onDate={setDate} open={open}/>
          </>}
          {tab === 'employees' && <Employees initialDate={date}/>}
          {tab === 'approvals' && <ManagerApprovalQueue resource={approvals} cinema={desk.data.cinemaName}/>}
          {tab === 'propose' && <ManagerCatalogProposal onDone={approvals.reload}/>}
          {tab === 'schedule' && <Schedule initialDate={date} open={open} cinemaId={desk.data.cinemaId}/>}
          {tab === 'checks' && <Checks key={checkShowtime || 'all'} initial={checkShowtime}/>}
          {tab === 'shifts' && <Shifts key="shift" initialDate={date}/>}
          {tab === 'cash' && <Shifts key="cash" initialDate={date} cash/>}
          {tab === 'refunds' && <Refunds/>}
          {tab === 'inventory' && <Inventory/>}
          {tab === 'rooms' && <Rooms/>}
          {tab === 'incidents' && <Incidents/>}
          {tab === 'maintenance' && <MaintenanceDesk/>}
          {tab === 'reports' && <Reports initialDate={date}/>}
          {tab === 'audit' && <Audit initialDate={date}/>}
        </>}
      </main>
    </div>
  </div>
}
