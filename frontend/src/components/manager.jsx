import { useEffect, useState } from 'react'
import { api, request } from '../api.js'
import { dateKey, money, seatTypeLabel } from '../lib.js'
import { Button, CinemaLogo, Empty, Field, Icon, Loading } from './ui.jsx'
import { IncidentList, useData } from './staff.jsx'
import { ManagerApprovalQueue, ManagerCatalogProposal } from './manager-approvals.jsx'
import './manager.css'
import './manager-shell.css'

const management = '/api/manager/management'
const operations = '/api/manager/operations'
const approval = '/api/admin/schedule-proposals'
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

function Screenings({ rows, onCheck, onPropose, onStatus }) {
  return <Table columns={['Suất chiếu', 'Tình trạng', 'Vé, lấp đầy', 'Nhân sự và cảnh báo', 'Thao tác']} rows={rows} render={(row) => [
    <><strong>{row.film}</strong><br/>{row.room} · {fmt(row.start)} – {row.end.slice(11, 16)}</>,
    text(row.status), <>{row.sold}/{row.capacity} · {frac(row.sold, row.capacity)}<br/>{row.checkedIn} đã kiểm</>,
    <>{row.assignedStaff} nhân viên{row.alerts.map((alert) => <p className="manager-alert" key={alert}>{alert}</p>)}</>,
    <div className="manager-actions"><Button variant="secondary" onClick={() => onCheck(row.id)}>Lượt kiểm vé</Button>
      {onPropose && !['CANCELLED', 'COMPLETED'].includes(row.status) && <Button variant="secondary" onClick={() => onPropose(row)}>Đề xuất giờ mới</Button>}
      {onStatus && row.status === 'SCHEDULED' && <Button variant="secondary" onClick={() => onStatus(row, 'OPEN_FOR_SALE')}>Mở bán</Button>}
      {onStatus && row.status === 'OPEN_FOR_SALE' && <Button variant="danger" onClick={() => onStatus(row, 'CANCELLED')}>Hủy suất</Button>}</div>,
  ]}/>
}

function Schedule({ initialDate, open, cinemaId }) {
  const [from, setFrom] = useState(initialDate)
  const [selected, choose] = useState(null)
  const timetable = useData(apiUrl(`${management}/schedule`, { from }))
  const proposals = useData(`${management}/proposals`)
  const options = useData(`${management}/schedule/options`)
  const [showCreate, setShowCreate] = useState(false)
  const [createError, setCreateError] = useState('')
  const [createBusy, setCreateBusy] = useState(false)
  const [quote, setQuote] = useState(null)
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
    try { await change(`${management}/showtimes`, body); form.reset(); setQuote(null); setShowCreate(false); timetable.reload() }
    catch (error) { setCreateError(error.message) } finally { setCreateBusy(false) }
  }
  const setStatus = async (row, status) => {
    const question = status === 'CANCELLED'
      ? `Hủy suất ${row.film} lúc ${fmt(row.start)}? Mọi vé đã bán được hoàn 100% và khách nhận thông báo. Không thể hoàn tác.`
      : `Bạn có chắc muốn mở bán suất ${row.film} lúc ${fmt(row.start)}?`
    if (!window.confirm(question)) return
    try { await change(`${management}/showtimes/${row.id}/status`, { status }, 'PATCH'); timetable.reload() }
    catch (error) { window.alert(error.message) }
  }
  return <>
    <section className="staff-card">
      <div className="manager-section-heading"><div><h2>Lịch chiếu 7 ngày</h2><p>Tạo lịch cho phim đã được Admin đưa lên hệ thống.</p></div>
        <Button onClick={() => setShowCreate(!showCreate)}>{showCreate ? 'Đóng biểu mẫu' : 'Tạo suất chiếu'}</Button></div>
      {showCreate && <section className="staff-result">
        <h3>Suất chiếu mới</h3>
        {createError && <p className="form-alert" role="alert">{createError}</p>}
        {options.error && <p className="form-alert">{options.error}</p>}
        <form onSubmit={createShowtime}>
          <div className="staff-fields">
            <Field label="Phim"><select name="movieId" required defaultValue=""><option value="">Chọn phim</option>
              {options.data?.movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title} · {movie.durationMinutes} phút</option>)}</select></Field>
            <Field label="Phòng chiếu"><select name="auditoriumId" required defaultValue=""><option value="">Chọn phòng đang hoạt động</option>
              {options.data?.rooms.filter((room) => room.status === 'ACTIVE').map((room) => <option key={room.id} value={room.id}>{room.name} · {room.available} ghế</option>)}</select></Field>
            <Field label="Bắt đầu chiếu"><input type="datetime-local" name="startTime" required onChange={() => setQuote(null)}/></Field>
            <Field label="Định dạng"><select name="format" defaultValue="2D" onChange={() => setQuote(null)}><option value="2D">2D</option><option value="3D">3D</option></select></Field>
            <Field label="Giá ghế thường"><input type="number" name="basePrice" min="0" step="1000" required/></Field>
          </div>
          <p>Giá từng loại ghế = giá ghế thường × số ô ghế + phụ thu của loại ghế (ghế đôi tính cả cặp). Hệ thống tự kiểm tra trùng phòng và thời gian dọn.</p>
          <Button type="button" variant="secondary" onClick={fillQuote}>Tính theo bảng giá</Button>
          {quote && <ul className="manager-price-rules">{quote.rules.map((rule) => <li key={rule}>{rule}</li>)}
            <li>Dự kiến: {(options.data?.seatTypes || []).map((type) => `${type.name} ${money(Number(quote.standardPrice) * Math.max(1, Number(type.seatSpan) || 1) + Number(type.surcharge || 0))}`).join(' · ')}</li></ul>}
          {!options.data?.movies.length && options.data && <p>Chưa có phim đủ điều kiện để tạo suất.</p>}
          <Button type="submit" busy={createBusy} disabled={!options.data?.movies.length || !options.data?.rooms.some((room) => room.status === 'ACTIVE')}>Lưu suất chiếu</Button>
        </form>
      </section>}
      <Day name="Ngày bắt đầu" value={from} onChange={setFrom}/>
      <Result resource={timetable}>{(rows) => <Screenings rows={rows} onCheck={(id) => open('checks', id)} onPropose={choose} onStatus={setStatus}/>}</Result>
      {selected && <section className="staff-result">
        <h3>Đề xuất cho suất #{selected.id} · {selected.film}</h3><p>Giờ hiện tại {fmt(selected.start)}</p>
        <ActionForm key={selected.id} label="Gửi cho Admin"
          action={(values) => change(`${management}/proposals`, { showtimeId: selected.id, ...values })} onDone={proposals.reload}>
          <Field label="Giờ chiếu mới (giờ Việt Nam)"><input name="start" type="datetime-local" required/></Field><Reason/>
        </ActionForm>
      </section>}
    </section>
    <section className="staff-card"><h2>Trạng thái đề xuất</h2>
      <Result resource={proposals}>{(rows) => <ProposalList rows={rows} reload={() => { proposals.reload(); timetable.reload() }}/>}</Result>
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

function Shifts({ initialDate, cash = false }) {
  const [from, setFrom] = useState(initialDate)
  const result = useData(apiUrl(`${management}/shifts`, { from }))
  const employees = useData(cash ? null : `${operations}/staff`)
  const screen = useData(cash ? null : apiUrl(`${management}/schedule`, { from }))
  const [selected, choose] = useState(null)
  const current = result.data?.find((row) => row.id === selected)
  const [opening, setOpening] = useState('')
  const [actual, setActual] = useState('')
  const reload = () => { result.reload(); screen.reload() }
  const markAbsent = async (row) => {
    const reason = window.prompt(`Ghi nhận lý do vắng ca của ${row.employee}:`, 'Không xác nhận bắt đầu ca')
    if (!reason?.trim()) return
    try { await change(`${management}/shifts/${row.id}/absence`, { reason: reason.trim() }); reload() }
    catch (error) { window.alert(error.message) }
  }
  return <section className="staff-card"><h2>{cash ? 'Đối soát và chốt tiền mặt theo ca' : 'Lịch làm 7 ngày'}</h2>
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
  </section>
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
      <p>Sơ đồ được tạo tự động theo số hàng, số cột và loại ghế mặc định.</p>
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
        <Button variant="secondary" onClick={() => { selectRoom(String(r.id)); selectSeat('') }}>Mở phòng</Button>]}/>}</Result>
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
          'STOCK_ADJUST', 'SEAT_STATUS', 'ROOM_STATUS', 'PROPOSE_SHOWTIME', 'REVIEW_SHOWTIME'].map((id) =>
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

function ProposalList({ rows, admin, reload }) {
  const [selected, setSelected] = useState(null)
  const current = rows.find((row) => row.id === selected)
  // Only the Admin decides; DRAFT is a proposal filed before Admin became the only approver.
  const actionable = (row) => admin && ['PENDING_APPROVAL', 'DRAFT'].includes(row?.status)
  return <>
    <Table columns={['Suất', 'Giờ hiện tại / đề xuất', 'Lý do', 'Trạng thái']} rows={rows} render={(row) => [
      <><strong>{row.film}</strong><br/>{row.cinema} · {row.room} · #{row.showtimeId}</>,
      <>{fmt(row.oldStart)}<br/>{fmt(row.newStart)}</>, <>{row.reason}<br/><small>{row.submittedBy}</small></>,
      <>{text(row.status)}{row.review && <p>{row.reviewedBy} · {row.review}</p>}
        {actionable(row) && <Button variant="secondary" onClick={() => setSelected(row.id)}>Xử lý đề xuất</Button>}
        {admin && row.status === 'APPROVED' && <a className="text-link" href="/showtime-management.html">Mở quản lý suất chiếu</a>}</>,
    ]}/>
    {actionable(current) && <section className="staff-result">
      <h3>Xử lý đề xuất #{current.id}</h3>
      <ActionForm key={current.id} label="Lưu quyết định" action={(v) => change(`${approval}/${current.id}/review`, {
        approved: v.decision === 'approve', note: v.reason,
      })} onDone={() => { setSelected(null); reload() }}>
        <Field label="Quyết định"><select name="decision" required><option value="approve">Duyệt và áp dụng giờ mới</option><option value="reject">Từ chối</option></select></Field>
        <Reason label="Ghi chú xử lý"/>
      </ActionForm>
    </section>}
  </>
}

export function AdminScheduleProposals() {
  const [status, setStatus] = useState('PENDING_APPROVAL')
  const proposals = useData(apiUrl(approval, { status }))
  return <main className="staff-workspace"><section className="staff-card">
    <h2>Duyệt đề xuất lịch chiếu</h2>
    <p>Duyệt là áp dụng giờ mới ngay và báo cho khách đã đặt vé của suất đó. Từ chối cần ghi lý do để quản lý rạp nắm được.</p>
    <Field label="Trạng thái"><select value={status} onChange={(event) => setStatus(event.target.value)}>
      <option value="">Tất cả</option>{['PENDING_APPROVAL', 'APPROVED', 'REJECTED'].map((item) => <option key={item} value={item}>{text(item)}</option>)}
    </select></Field>
    <Result resource={proposals}>{(rows) => <ProposalList rows={rows} admin reload={proposals.reload}/>}</Result>
  </section></main>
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
