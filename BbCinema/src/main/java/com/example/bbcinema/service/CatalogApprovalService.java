package com.example.bbcinema.service;

import com.example.bbcinema.dto.CinemaDtos.AuditoriumRequest;
import com.example.bbcinema.dto.MovieDtos.MovieRequest;
import com.example.bbcinema.dto.SeatLayoutDtos.CopyLayoutRequest;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeRequest;
import com.example.bbcinema.dto.ShowtimeDtos.StatusRequest;
import com.example.bbcinema.enums.ApprovalStatus;
import com.example.bbcinema.enums.CinemaStatus;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.enums.UserStatus;
import com.example.bbcinema.model.cinema.Auditorium;
import com.example.bbcinema.model.cinema.Cinema;
import com.example.bbcinema.model.cinema.SeatType;
import com.example.bbcinema.model.movie.Movie;
import com.example.bbcinema.model.management.ApprovalRequest;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import static com.example.bbcinema.enums.ApprovalStatus.*;

@Service
@Transactional
public class CatalogApprovalService {
    private static final String REQUEST_TYPE = "CATALOG_CREATE";
    public record ProposedSlot(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long movieId,
                               @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long auditoriumId,
                               @jakarta.validation.constraints.NotNull LocalDateTime startTime) {}
    public enum Kind { MOVIE, SHOWTIME, ROOM, ROOM_COPY }
    public record Screening(String movieTitle, String roomName, LocalDateTime endTime, LocalDateTime readyTime) {}
    public record Entry(Long id, Kind kind, Long cinemaId, String cinema, String proposal, JsonNode details,
                        ApprovalStatus status, String requestedBy, String preparedBy, String reviewedBy,
                        String reviewNote, Long targetId, LocalDateTime createdAt, Screening screening) {}
    private record Payload(String proposal, JsonNode details, String preparedBy, String uploadedPoster, Long sourceRoom) {}

    private final EntityManager em;
    private final UserRepository users;
    private final ObjectMapper json;
    private final MovieManagementService movies;
    private final ShowtimeManagementService showtimes;
    private final CinemaManagementService cinemas;
    private final SeatLayoutService layouts;
    private final MoviePosterStorage posters;
    private final Clock clock;

    public CatalogApprovalService(EntityManager em, UserRepository users, ObjectMapper json, MovieManagementService movies,
                                  ShowtimeManagementService showtimes, CinemaManagementService cinemas,
                                  SeatLayoutService layouts, MoviePosterStorage posters, Clock clock) {
        this.em = em;
        this.users = users;
        this.json = json;
        this.movies = movies;
        this.showtimes = showtimes;
        this.cinemas = cinemas;
        this.layouts = layouts;
        this.posters = posters;
        this.clock = clock;
    }

    /** A manager's proposal waits for an Admin, who either prepares and applies it or rejects it. */
    public Entry propose(String email, Kind kind, String proposal, ProposedSlot slot) {
        if (kind == Kind.ROOM_COPY) throw error(HttpStatus.BAD_REQUEST, "Chọn đề xuất tạo phòng mới");
        User manager = user(email);
        Cinema cinema = StaffScope.require(manager, "MANAGER");
        if (kind == Kind.SHOWTIME) {
            if (slot == null) throw error(HttpStatus.BAD_REQUEST, "Chọn phim, phòng và giờ bắt đầu cho suất chiếu");
            showtimes.checkNewSlot(cinema.getId(), slot.auditoriumId(), slot.movieId(), slot.startTime());
        }
        ApprovalRequest request = newRequest(manager, cinema, kind, PENDING_APPROVAL);
        request.setPayloadJson(encode(new Payload(proposal.trim(), kind == Kind.SHOWTIME ? json.valueToTree(slot) : null, null, null, null)));
        em.persist(request);
        return entry(request);
    }

    /**
     * Admin creates catalog content, which takes effect at once. With {@code proposalId} it is the Admin's approval
     * of a manager's proposal: the prepared content is applied and the proposal is closed as approved. Either way the
     * record stays in the approval history.
     */
    public Entry submit(String email, Kind kind, Long cinemaId, Long proposalId, Object details,
                        MultipartFile poster, Long sourceRoom) {
        User admin = administrator(email);
        Cinema cinema = null;
        if (cinemaId != null) {
            cinema = em.find(Cinema.class, cinemaId);
            if (cinema == null || cinema.getStatus() != CinemaStatus.ACTIVE) {
                throw error(HttpStatus.BAD_REQUEST, "Chọn rạp đang hoạt động");
            }
        } else if (kind != Kind.MOVIE) {
            throw error(HttpStatus.BAD_REQUEST, "Chọn rạp đang hoạt động");
        }
        ApprovalRequest request;
        String proposal = null;
        if (proposalId == null) {
            request = newRequest(admin, cinema, kind, APPROVED);
        } else {
            request = locked(proposalId);
            boolean sameCinema = kind == Kind.MOVIE || (request.getCinema() != null && request.getCinema().getId().equals(cinemaId));
            if (!request.getTargetTable().equals(kind.name()) || !sameCinema) {
                throw error(HttpStatus.BAD_REQUEST, "Loại nội dung hoặc rạp không khớp với đề xuất");
            }
            if (!awaitingAdmin(request)) throw error(HttpStatus.CONFLICT, "Đề xuất đã được xử lý");
            proposal = payload(request).proposal();
        }
        if (kind == Kind.SHOWTIME) {
            var slot = (ShowtimeRequest) details;
            showtimes.checkNewSlot(cinemaId, slot.auditoriumId(), slot.movieId(), slot.startTime());
        }
        String posterUrl = poster == null || poster.isEmpty() ? null : posters.store(poster);
        if (posterUrl != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) posters.deleteCreated(posterUrl);
                }
            });
        }
        request.setPayloadJson(encode(new Payload(proposal, json.valueToTree(details), admin.getFullName(), posterUrl, sourceRoom)));
        if (proposalId == null) em.persist(request);
        request.setTargetRecordId(publish(request));
        close(request, admin, APPROVED, proposalId == null ? "Admin tạo trực tiếp" : "Admin duyệt và áp dụng");
        return entry(request);
    }

    @Transactional(readOnly = true)
    public List<Entry> list(String email, boolean admin) {
        Long cinema = admin ? null : StaffScope.require(user(email), "MANAGER").getId();
        if (admin) administrator(email);
        return em.createQuery("""
                select r from ApprovalRequest r left join fetch r.cinema c join fetch r.requestedBy
                left join fetch r.reviewedByManager
                where r.requestType = :type and (:all = true or c.id = :cinema)
                order by case when r.status in (:pending, :draft) then 0 else 1 end, r.id desc
                """, ApprovalRequest.class)
                .setParameter("type", REQUEST_TYPE).setParameter("all", admin)
                .setParameter("cinema", cinema == null ? 0L : cinema)
                .setParameter("pending", PENDING_APPROVAL).setParameter("draft", DRAFT)
                .setMaxResults(200).getResultList().stream().map(this::entry).toList();
    }

    /** Admin turns down a manager's proposal. Approving goes through {@link #submit} with the prepared content. */
    public Entry reject(String email, Long id, String note) {
        User admin = administrator(email);
        ApprovalRequest request = locked(id);
        if (!awaitingAdmin(request)) throw error(HttpStatus.CONFLICT, "Đề xuất đã được xử lý");
        close(request, admin, REJECTED, note.trim());
        return entry(request);
    }

    private void close(ApprovalRequest request, User admin, ApprovalStatus status, String note) {
        request.setStatus(status);
        request.setReviewedAt(LocalDateTime.now(clock));
        request.setReviewedByManager(admin);
        request.setReviewNote(note);
    }

    /** DRAFT is the status manager proposals were filed under before Admin became the approver. */
    private static boolean awaitingAdmin(ApprovalRequest request) {
        return request.getStatus() == PENDING_APPROVAL || request.getStatus() == DRAFT;
    }

    private Long publish(ApprovalRequest request) {
        Payload body = payload(request);
        Long cinema = request.getCinema() == null ? null : request.getCinema().getId();
        return switch (Kind.valueOf(request.getTargetTable())) {
            case MOVIE -> {
                MovieRequest movie = decode(body.details(), MovieRequest.class);
                if (body.uploadedPoster() != null) {
                    movie = new MovieRequest(movie.title(), movie.description(), movie.durationMinutes(), movie.ageRating(),
                            movie.castList(), movie.director(), body.uploadedPoster(), movie.trailerUrl(), movie.releaseDate(),
                            movie.status(), movie.genreIds());
                }
                yield movies.createMovie(movie).id();
            }
            case ROOM -> cinemas.createAuditorium(Objects.requireNonNull(cinema), decode(body.details(), AuditoriumRequest.class)).id();
            case ROOM_COPY -> layouts.copyLayout(Objects.requireNonNull(body.sourceRoom()), decode(body.details(), CopyLayoutRequest.class)).auditoriumId();
            case SHOWTIME -> {
                var showtime = showtimes.createShowtime(decode(body.details(), ShowtimeRequest.class));
                yield showtimes.updateStatus(showtime.id(), new StatusRequest(ShowtimeStatus.OPEN_FOR_SALE)).id();
            }
        };
    }

    private ApprovalRequest newRequest(User actor, Cinema cinema, Kind kind, ApprovalStatus status) {
        ApprovalRequest request = new ApprovalRequest();
        request.setRequestType(REQUEST_TYPE);
        request.setTargetTable(kind.name());
        request.setRequestedBy(actor);
        request.setCinema(cinema);
        request.setStatus(status);
        return request;
    }

    private ApprovalRequest locked(Long id) {
        ApprovalRequest request = em.find(ApprovalRequest.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (request == null || !REQUEST_TYPE.equals(request.getRequestType())) {
            throw error(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu");
        }
        return request;
    }

    private Entry entry(ApprovalRequest request) {
        Payload payload = payload(request);
        JsonNode details = payload.details();
        if (details != null && payload.uploadedPoster() != null && details.isObject()) {
            var withPoster = (com.fasterxml.jackson.databind.node.ObjectNode) details.deepCopy();
            withPoster.put("posterUrl", payload.uploadedPoster());
            details = withPoster;
        }
        Kind kind = Kind.valueOf(request.getTargetTable());
        Screening screening = kind == Kind.SHOWTIME && details != null ? screening(details) : null;
        Cinema cinema = request.getCinema();
        return new Entry(request.getId(), kind, cinema == null ? null : cinema.getId(),
                cinema == null ? "Toàn chuỗi" : cinema.getCinemaName(), payload.proposal(), details, request.getStatus(),
                request.getRequestedBy().getFullName(), payload.preparedBy(),
                request.getReviewedByManager() == null ? null : request.getReviewedByManager().getFullName(),
                request.getReviewNote(), request.getTargetRecordId(), request.getCreatedAt(), screening);
    }

    private Screening screening(JsonNode details) {
        JsonNode startTime = details.get("startTime");
        ProposedSlot slot = new ProposedSlot(details.hasNonNull("movieId") ? details.get("movieId").asLong() : null,
                details.hasNonNull("auditoriumId") ? details.get("auditoriumId").asLong() : null,
                startTime == null || startTime.isNull() ? null : decode(startTime, LocalDateTime.class));
        Movie movie = slot.movieId() == null ? null : em.find(Movie.class, slot.movieId());
        Auditorium room = slot.auditoriumId() == null ? null : em.find(Auditorium.class, slot.auditoriumId());
        LocalDateTime end = movie != null && movie.getDurationMinutes() != null && slot.startTime() != null
                ? slot.startTime().plusMinutes(movie.getDurationMinutes()) : null;
        for (JsonNode price : details.path("prices")) {
            if (!(price instanceof com.fasterxml.jackson.databind.node.ObjectNode line)) continue;
            SeatType type = em.find(SeatType.class, line.path("seatTypeId").asInt());
            if (type != null) line.put("seatTypeName", type.getTypeName());
        }
        return new Screening(movie == null ? null : movie.getTitle(), room == null ? null : room.getName(), end,
                end == null ? null : end.plusMinutes(ShowtimeManagementService.CLEANING_MINUTES));
    }

    private Payload payload(ApprovalRequest request) {
        try { return json.readValue(request.getPayloadJson(), Payload.class); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Dữ liệu duyệt không hợp lệ", ex); }
    }

    private String encode(Payload payload) {
        try { return json.writeValueAsString(payload); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Không lưu được dữ liệu duyệt", ex); }
    }

    private <T> T decode(JsonNode details, Class<T> type) {
        try { return json.treeToValue(details, type); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Bản gửi duyệt không hợp lệ", ex); }
    }

    private User user(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow(() -> error(HttpStatus.FORBIDDEN, "Tài khoản không có quyền"));
    }

    private User administrator(String email) {
        User user = user(email);
        if (user.getStatus() != UserStatus.ACTIVE || !StaffScope.hasRole(user, "ADMIN")) {
            throw error(HttpStatus.FORBIDDEN, "Chỉ Admin được thực hiện");
        }
        return user;
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
