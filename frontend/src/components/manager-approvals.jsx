import { useState } from 'react'
import { request } from '../api.js'
import { money, seatTypeLabel } from '../lib.js'
import { Button, Field, Loading } from './ui.jsx'
import { useData } from './staff.jsx'

const endpoint = '/api/manager/catalog-approvals'
const kinds = { SHOWTIME: 'Suất chiếu', MOVIE: 'Phim', ROOM: 'Phòng chiếu', ROOM_COPY: 'Bản sao phòng chiếu' }
const states = { PENDING_APPROVAL: 'Chờ Admin duyệt', APPROVED: 'Đã duyệt · đã áp dụng', REJECTED: 'Admin từ chối' }
// DRAFT is how proposals were filed before Admin became the only approver; it still waits for the Admin.
const stateOf = (row) => row.status === 'DRAFT' ? 'PENDING_APPROVAL' : row.status
const labels = { NOW_SHOWING: 'Đang chiếu', COMING_SOON: 'Sắp chiếu', ACTIVE: 'Hoạt động', HIDDEN: 'Ẩn',
  ENDED: 'Đã kết thúc', INACTIVE: 'Ngừng hoạt động', MAINTENANCE: 'Bảo trì' }
const displayTime = (iso) => iso ? `${iso.slice(11, 16)} · ${iso.slice(8, 10)}/${iso.slice(5, 7)}/${iso.slice(0, 4)}` : '—'

function ApprovalCard({ row }) {
  const details = row.details || {}
  const screening = row.kind === 'SHOWTIME'
  const slot = row.screening
  const state = stateOf(row)
  const title = screening ? slot?.movieTitle : details.title || details.name
  const entries = screening ? [
    ['Phòng chiếu', slot?.roomName || (details.auditoriumId && `Phòng #${details.auditoriumId}`)],
    ['Bắt đầu chiếu', details.startTime && displayTime(details.startTime)],
    ['Kết thúc phim', slot?.endTime && displayTime(slot.endTime)],
    ['Phòng sẵn sàng sau khi dọn', slot?.readyTime && displayTime(slot.readyTime)],
    ['Định dạng', details.format || (details.basePrice != null ? '2D' : null)],
    ['Giá cơ sở', details.basePrice != null ? money(details.basePrice) : null],
    ['Giá theo loại ghế', details.prices?.map(({ seatTypeId, price, seatTypeName }) =>
      `${seatTypeName ? seatTypeLabel(seatTypeName) : `Loại ghế #${seatTypeId}`} – ${money(price)}`).join(' · ')],
  ] : [
    ['Ngày phát hành', details.releaseDate], ['Thời lượng', details.durationMinutes && `${details.durationMinutes} phút`],
    ['Phân loại', details.ageRating], ['Đạo diễn', details.director], ['Diễn viên', details.castList],
    ['Mô tả', details.description], ['Số hàng', details.totalRows], ['Số cột', details.totalCols],
    ['Trạng thái', labels[details.status] || details.status],
  ]
  return <article className="manager-approval-card">
    <header><div><p>{kinds[row.kind]} · #{row.id}</p><h3>{title || (screening && details.movieId ? `Phim #${details.movieId}` : kinds[row.kind])}</h3></div>
      <span className="manager-approval-state" data-state={state}>{states[state]}</span></header>
    <p className="manager-approval-meta">{row.cinema} · {row.proposal ? `Đề xuất bởi ${row.requestedBy}` : `Admin tạo trực tiếp · ${row.requestedBy}`}</p>
    {row.proposal && <p className="manager-approval-note">{row.proposal}</p>}
    {entries.some(([, value]) => value) && <dl>{entries.filter(([, value]) => value).map(([name, value]) =>
      <div key={name}><dt>{name}</dt><dd>{value}</dd></div>)}</dl>}
    {state === 'PENDING_APPROVAL' && <p className="manager-approval-meta">Đang chờ Admin duyệt. Nội dung chưa có hiệu lực.</p>}
    {row.reviewNote && <p className="manager-approval-note"><strong>{row.reviewedBy} · </strong>{row.reviewNote}</p>}
  </article>
}

export function ManagerApprovalQueue({ resource, cinema }) {
  const [status, setStatus] = useState('')
  const [kind, setKind] = useState('')
  const rows = resource.data?.filter((row) => (!status || stateOf(row) === status) && (!kind || row.kind === kind))
  return <section className="staff-card manager-approvals">
    <div className="manager-approval-heading"><div><h2>Đề xuất của {cinema}</h2>
      <p>Theo dõi đề xuất đã gửi Admin và nội dung Admin đã áp dụng cho rạp.</p></div>
      <Button variant="secondary" icon="refresh" onClick={() => resource.reload()}>Tải lại</Button></div>
    <div className="staff-fields">
      <Field label="Trạng thái"><select value={status} onChange={(event) => setStatus(event.target.value)}>
        <option value="">Tất cả trạng thái</option>{Object.entries(states).map(([id, name]) => <option key={id} value={id}>{name}</option>)}
      </select></Field>
      <Field label="Loại nội dung"><select value={kind} onChange={(event) => setKind(event.target.value)}>
        <option value="">Tất cả nội dung</option>{Object.entries(kinds).map(([id, name]) => <option key={id} value={id}>{name}</option>)}
      </select></Field>
    </div>
    {resource.error ? <p className="form-alert" role="alert">{resource.error}</p> : !rows ? <Loading/> : !rows.length
      ? <p className="manager-approval-empty">Không có đề xuất phù hợp.</p>
      : rows.map((row) => <ApprovalCard key={row.id} row={row}/>)}
  </section>
}

export function ManagerCatalogProposal({ onDone }) {
  const [kind, setKind] = useState('SHOWTIME')
  const [busy, setBusy] = useState(false)
  const [feedback, setFeedback] = useState(null)
  const screening = kind === 'SHOWTIME'
  const rooms = useData(screening ? '/api/manager/management/rooms' : null)
  const showing = useData(screening ? '/api/movies/now-showing' : null)
  const upcoming = useData(screening ? '/api/movies/coming-soon' : null)
  const optionsError = rooms.error || showing.error || upcoming.error
  const ready = rooms.data && showing.data && upcoming.data
  const submit = async (event) => {
    event.preventDefault()
    const form = event.currentTarget
    const { proposal, movieId, auditoriumId, startTime } = Object.fromEntries(new FormData(form))
    setBusy(true); setFeedback(null)
    try {
      const slot = screening ? { movieId: Number(movieId), auditoriumId: Number(auditoriumId), startTime } : null
      await request(endpoint, { method: 'POST', body: { kind, proposal: proposal.trim(), slot } })
      form.reset(); onDone(); setFeedback({ message: 'Đã gửi đề xuất. Nội dung chỉ có hiệu lực khi Admin duyệt.' })
    } catch (error) { setFeedback({ error: error.message }) } finally { setBusy(false) }
  }
  return <section className="staff-card">
    <h2>Gửi đề xuất cho Admin</h2><p>Admin sẽ duyệt (áp dụng ngay) hoặc từ chối kèm lý do. Theo dõi kết quả ở mục Đề xuất đã gửi. Suất chiếu tại rạp bạn vẫn có thể tự xếp trong mục Lịch chiếu.</p>
    <form className="manager-action-form" onSubmit={submit}>
      <Field label="Loại đề xuất"><select value={kind} onChange={(event) => { setKind(event.target.value); setFeedback(null) }}>
        {['SHOWTIME', 'MOVIE', 'ROOM'].map((id) => <option key={id} value={id}>{kinds[id]} mới</option>)}
      </select></Field>
      {screening && <>
        {optionsError && <p className="form-alert" role="alert">{optionsError}</p>}
        <div className="staff-fields"><Field label="Phim"><select name="movieId" required defaultValue="">
          <option value="">Chọn phim</option>{[...(showing.data || []), ...(upcoming.data || [])].map((movie) => <option key={movie.id} value={movie.id}>{movie.title}</option>)}
        </select></Field>
        <Field label="Phòng"><select name="auditoriumId" required defaultValue="">
          <option value="">Chọn phòng</option>{rooms.data?.filter((room) => room.status === 'ACTIVE').map((room) => <option key={room.id} value={room.id}>{room.name}</option>)}
        </select></Field>
        <Field label="Giờ bắt đầu (giờ Việt Nam)"><input name="startTime" type="datetime-local" required/></Field></div>
        <p>Chừa 15 phút dọn phòng sau khi phim kết thúc.</p>
      </>}
      <Field label="Nội dung đề xuất"><textarea name="proposal" rows={4} maxLength={2000} required/></Field>
      <Button type="submit" busy={busy} disabled={screening && !ready}>Gửi đề xuất</Button>
      {feedback?.error && <p className="form-alert" role="alert">{feedback.error}</p>}
      {feedback?.message && <p role="status">{feedback.message}</p>}
    </form>
  </section>
}
