const image = (name) => `/images/${name}.jpg`

// Dữ liệu minh hoạ được tách khỏi dữ liệu trả về từ Spring Boot.
export const demoMovies = [
  { id: 'demo-dune', title: 'Dune: Hành Tinh Cát – Phần Hai', originalTitle: 'DUNE: PART TWO', posterUrl: image('dune'), backdrop: image('dune-hero'), durationMinutes: 166, ageRating: 'T16', genres: ['Khoa học viễn tưởng', 'Phiêu lưu'], director: 'Denis Villeneuve', castList: 'Timothée Chalamet, Zendaya, Rebecca Ferguson', language: 'Tiếng Anh · Phụ đề Việt', description: 'Paul Atreides cùng Chani và những người Fremen bước vào hành trình trả thù những kẻ đã hủy hoại gia đình mình. Giữa tình yêu và số phận của vũ trụ, anh phải đối mặt với một tương lai chỉ mình anh có thể nhìn thấy.', score: '8.8', status: 'NOW_SHOWING', trailerUrl: 'https://www.youtube.com/watch?v=Way9Dexny3w' },
  { id: 'demo-kungfu', title: 'Kung Fu Panda 4', originalTitle: 'KUNG FU PANDA 4', posterUrl: image('kungfu'), backdrop: image('kungfu-hero'), durationMinutes: 94, ageRating: 'P', genres: ['Hoạt hình', 'Phiêu lưu'], director: 'Mike Mitchell', castList: 'Jack Black, Awkwafina, Viola Davis', language: 'Lồng tiếng Việt', description: 'Thần Long Đại Hiệp Po phải tìm kiếm và huấn luyện người kế nhiệm. Cùng một người bạn mới đầy bất ngờ, Po lên đường ngăn chặn một kẻ thù có khả năng biến hóa.', score: '8.2', status: 'NOW_SHOWING', trailerUrl: 'https://www.youtube.com/watch?v=_inKs4eeHiI' },
  { id: 'demo-inside', title: 'Những Mảnh Ghép Cảm Xúc 2', originalTitle: 'INSIDE OUT 2', posterUrl: image('inside'), backdrop: image('inside-hero'), durationMinutes: 96, ageRating: 'P', genres: ['Hoạt hình', 'Gia đình'], director: 'Kelsey Mann', castList: 'Amy Poehler, Maya Hawke, Kensington Tallman', language: 'Tiếng Anh · Phụ đề Việt', description: 'Riley bước vào tuổi mới và những cảm xúc mới cũng ghé thăm. Vui Vẻ, Buồn Bã và cả nhóm phải học cách chung sống với Lo Âu trong chuyến phiêu lưu đầy màu sắc bên trong tâm trí.', score: '8.6', status: 'NOW_SHOWING', trailerUrl: 'https://www.youtube.com/watch?v=LEjhY15eCx0' },
  { id: 'demo-godzilla', title: 'Godzilla x Kong: Đế Chế Mới', originalTitle: 'GODZILLA X KONG', posterUrl: image('godzilla'), backdrop: image('godzilla-hero'), durationMinutes: 115, ageRating: 'T13', genres: ['Hành động', 'Phiêu lưu'], director: 'Adam Wingard', castList: 'Rebecca Hall, Brian Tyree Henry, Dan Stevens', language: 'Tiếng Anh · Phụ đề Việt', description: 'Hai Titan huyền thoại đứng trước một hiểm họa khổng lồ ẩn sâu dưới lòng đất. Những bí mật về nguồn gốc và thế giới của chúng dần được hé lộ.', score: '8.0', status: 'NOW_SHOWING', trailerUrl: 'https://www.youtube.com/watch?v=lV1OOlGwExM' },
  { id: 'demo-exhuma', title: 'Quật Mộ Trùng Ma', originalTitle: 'EXHUMA', posterUrl: image('exhuma'), backdrop: image('exhuma'), durationMinutes: 134, ageRating: 'T16', genres: ['Kinh dị', 'Bí ẩn'], director: 'Jang Jae-hyun', castList: 'Choi Min-sik, Kim Go-eun, Yoo Hae-jin', language: 'Tiếng Hàn · Phụ đề Việt', description: 'Một nhóm chuyên gia thực hiện nghi lễ di dời ngôi mộ cổ. Nhưng khi lớp đất cuối cùng được mở ra, họ vô tình đánh thức những bí mật không nên bị chạm tới.', score: '8.4', status: 'NOW_SHOWING', trailerUrl: 'https://www.youtube.com/results?search_query=Exhuma+official+trailer' },
  { id: 'demo-deadpool', title: 'Deadpool & Wolverine', originalTitle: 'DEADPOOL & WOLVERINE', posterUrl: image('deadpool'), backdrop: image('deadpool'), durationMinutes: 128, ageRating: 'T18', genres: ['Hành động', 'Hài'], director: 'Shawn Levy', castList: 'Ryan Reynolds, Hugh Jackman', language: 'Tiếng Anh · Phụ đề Việt', description: 'Một cuộc hội ngộ khó đoán, hai người hùng khác biệt và một chuyến phiêu lưu làm đảo lộn mọi quy tắc.', score: '8.5', status: 'COMING_SOON', trailerUrl: 'https://www.youtube.com/watch?v=73_1biulkYk' },
  { id: 'demo-wild', title: 'Robot Hoang Dã', originalTitle: 'THE WILD ROBOT', posterUrl: image('wild'), backdrop: image('wild'), durationMinutes: 102, ageRating: 'P', genres: ['Hoạt hình', 'Gia đình'], director: 'Chris Sanders', castList: 'Lupita Nyong’o, Pedro Pascal, Kit Connor', language: 'Lồng tiếng Việt', description: 'Một robot lạc trên hòn đảo hoang học cách kết bạn với thiên nhiên và khám phá ý nghĩa của sự gắn kết.', score: '8.7', status: 'COMING_SOON', trailerUrl: 'https://www.youtube.com/watch?v=67vbA5ZJdKQ' },
]

export const demoCinemas = [
  { id: 'demo-thuduc', cinemaName: 'BB Cinema Thủ Đức', address: 'Khu đô thị Đại học Quốc gia, TP. Thủ Đức, TP. Hồ Chí Minh', city: 'TP. Hồ Chí Minh', rooms: 6 },
  { id: 'demo-saigon', cinemaName: 'BB Cinema Sài Gòn', address: 'Khu trung tâm Quận 1, TP. Hồ Chí Minh', city: 'TP. Hồ Chí Minh', rooms: 8 },
  { id: 'demo-hanoi', cinemaName: 'BB Cinema Hà Nội', address: 'Khu trung tâm Cầu Giấy, Hà Nội', city: 'Hà Nội', rooms: 5 },
  { id: 'demo-danang', cinemaName: 'BB Cinema Đà Nẵng', address: 'Khu trung tâm Hải Châu, Đà Nẵng', city: 'Đà Nẵng', rooms: 4 },
]

export const defaultBanners = [
  { id: 'banner-dune', title: 'HÀNH TINH CÁT', eyebrow: 'ĐẠI CẢNH ĐIỆN ẢNH · TRẢI NGHIỆM MÀN ẢNH LỚN', subtitle: 'PHẦN HAI', description: 'Vượt qua nỗi sợ. Bước vào huyền thoại.', image: image('dune-hero'), movieId: 'demo-dune', active: true, tone: 'sand', badge: 'T16', meta: 'Khoa học viễn tưởng · 166 phút' },
  { id: 'banner-inside', title: 'CẢM XÚC MỚI.', eyebrow: 'MỘT CHUYẾN PHIÊU LƯU CHO CẢ GIA ĐÌNH', subtitle: 'NIỀM VUI MỚI.', description: 'Cùng nhau lớn lên, cùng nhau cảm nhận.', image: image('inside-hero'), movieId: 'demo-inside', active: true, tone: 'blue', badge: 'P', meta: 'Hoạt hình · 96 phút' },
  { id: 'banner-kungfu', title: 'THẦN LONG', eyebrow: 'SẴN SÀNG CHO MỘT HÀNH TRÌNH MỚI?', subtitle: 'TRỞ LẠI.', description: 'Một cuộc phiêu lưu đầy tiếng cười đang chờ bạn.', image: image('kungfu-hero'), movieId: 'demo-kungfu', active: true, tone: 'green', badge: 'P', meta: 'Hoạt hình · 94 phút' },
]

export const combos = [
  { id: 'solo', name: 'Combo Một Mình Chill', description: '1 bắp caramel (M) + 1 nước ngọt (L)', price: 79000, oldPrice: 95000, kind: 'solo', tag: 'Vừa đủ vui' },
  { id: 'couple', name: 'Combo Đôi Hoàn Hảo', description: '1 bắp caramel (L) + 2 nước ngọt (L)', price: 109000, oldPrice: 135000, kind: 'couple', tag: 'Được yêu thích' },
  { id: 'family', name: 'Combo Cả Nhà Vui', description: '2 bắp caramel (L) + 3 nước ngọt (L)', price: 189000, oldPrice: 225000, kind: 'family', tag: 'Đi cùng nhau' },
]

export const offers = [
  { id: 'member', title: 'Xem phim hay,\nnhận ngay ưu đãi.', text: 'Giảm 10% cho hành trình điện ảnh của bạn.', code: 'BBCINEMA10', theme: 'mint', label: 'ĐẶC QUYỀN THÀNH VIÊN', icon: 'ticket' },
  { id: 'tuesday', title: 'Thứ Ba vui vẻ.\nGiá vé nhẹ tênh.', text: 'Một cuộc hẹn điện ảnh giữa tuần thật chill.', theme: 'peach', label: 'HẸN NHAU TẠI RẠP', icon: 'film' },
  { id: 'combo', title: 'Thêm bắp nước,\nthêm trọn niềm vui.', text: 'Khám phá combo dành riêng cho hội bạn.', theme: 'lavender', label: 'BẮP NƯỚC & BẠN BÈ', icon: 'popcorn' },
]
