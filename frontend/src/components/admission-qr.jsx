import { useEffect, useState } from 'react'
import QRCode from 'qrcode'

export function AdmissionQr({ code, seat, demo }) {
  const [image, setImage] = useState(null)
  useEffect(() => {
    let active = true
    QRCode.toString(code, { type: 'svg', margin: 4, width: 168, errorCorrectionLevel: 'M' })
      .then((svg) => { if (active) setImage({ code, src: 'data:image/svg+xml,' + encodeURIComponent(svg) }) })
      .catch(() => {})
    return () => { active = false }
  }, [code])
  return <figure className="admission-qr">
    <figcaption><strong>{seat ? `Ghế ${seat}` : 'Mã kiểm vé'}</strong>{demo && <small>Vé mô phỏng</small>}</figcaption>
    {image?.code === code && <img src={image.src} width="168" height="168" alt={`QR kiểm vé${seat ? ` ghế ${seat}` : ''}`}/>}
    <code>{code}</code>
  </figure>
}
