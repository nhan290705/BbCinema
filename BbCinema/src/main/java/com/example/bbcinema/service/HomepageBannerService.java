package com.example.bbcinema.service;

import com.example.bbcinema.dto.BannerDtos.*;
import com.example.bbcinema.enums.MovieStatus;
import com.example.bbcinema.model.movie.HomepageBanner;
import com.example.bbcinema.model.movie.Movie;
import com.example.bbcinema.repository.HomepageBannerRepository;
import com.example.bbcinema.repository.MovieRepository;
import com.example.bbcinema.validation.PosterUrlValidator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
@Transactional(readOnly = true)
public class HomepageBannerService {
    private static final Set<String> BUILTIN_IMAGES = Set.of("/images/dune-hero.jpg", "/images/inside-hero.jpg", "/images/kungfu-hero.jpg");
    private final HomepageBannerRepository banners;
    private final MovieRepository movies;
    private final MoviePosterStorage storage;

    public HomepageBannerService(HomepageBannerRepository banners, MovieRepository movies, MoviePosterStorage storage) {
        this.banners = banners;
        this.movies = movies;
        this.storage = storage;
    }

    public List<BannerResponse> list(boolean admin) {
        return (admin ? banners.findByDeletedFalseOrderBySortOrderAscIdAsc()
                : banners.findByDeletedFalseAndActiveTrueOrderBySortOrderAscIdAsc()).stream().map(this::response).toList();
    }

    @Transactional
    public BannerResponse create(BannerRequest body, MultipartFile image) {
        if (banners.findByDeletedFalseOrderBySortOrderAscIdAsc().size() >= 1000) throw bad("Tối đa 1.000 banner");
        return save(new HomepageBanner(), body, image);
    }

    @Transactional
    public BannerResponse update(Long id, BannerRequest body, MultipartFile image) {
        HomepageBanner banner = locked(id);
        requireVersion(banner, body.version());
        return save(banner, body, image);
    }

    @Transactional
    public void delete(Long id, Long version) {
        HomepageBanner banner = locked(id);
        requireVersion(banner, version);
        // Retain image/history and the initialization marker; deleting every slide must stay deleted after restart.
        banner.setDeleted(true);
        banner.setActive(false);
    }

    @Transactional
    public List<BannerResponse> reorder(ReorderRequest body) {
        List<HomepageBanner> current = banners.findAllForUpdate();
        Map<Long, HomepageBanner> byId = new HashMap<>();
        current.forEach(b -> byId.put(b.getId(), b));
        Set<Long> ids = new HashSet<>();
        for (BannerVersion item : body.banners()) {
            if (!ids.add(item.id())) throw bad("Danh sách có banner trùng lặp");
            HomepageBanner banner = byId.get(item.id());
            if (banner == null) throw conflict();
            requireVersion(banner, item.version());
        }
        if (!ids.equals(byId.keySet())) throw conflict();
        for (int i = 0; i < body.banners().size(); i++) byId.get(body.banners().get(i).id()).setSortOrder(i);
        banners.flush();
        return list(true);
    }

    private BannerResponse save(HomepageBanner banner, BannerRequest body, MultipartFile image) {
        Movie movie = body.movieId() == null ? null : movies.findById(body.movieId())
                .filter(m -> m.getStatus() != MovieStatus.HIDDEN && m.getStatus() != MovieStatus.ENDED)
                .orElseThrow(() -> bad("Phim liên kết không tồn tại hoặc không còn hiển thị"));
        String url = body.image() == null ? null : body.image().trim();
        if (image == null && (url == null || url.isBlank()
                || (!BUILTIN_IMAGES.contains(url) && !new PosterUrlValidator().isValid(url, null)))) {
            throw bad("Chọn ảnh banner JPG/PNG hoặc nhập đường dẫn ảnh HTTP/HTTPS hợp lệ");
        }
        String created = image == null ? null : storage.store(image);
        if (created != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) storage.deleteCreated(created);
                }
            });
        }
        banner.setTitle(body.title().trim());
        banner.setSubtitle(trim(body.subtitle()));
        banner.setEyebrow(trim(body.eyebrow()));
        banner.setDescription(trim(body.description()));
        banner.setImage(created == null ? url : created);
        banner.setTone(body.tone());
        banner.setMeta(trim(body.meta()));
        banner.setBadge(body.badge());
        banner.setActive(body.active());
        banner.setSortOrder(body.sortOrder());
        banner.setMovie(movie);
        return response(banners.saveAndFlush(banner));
    }

    @Transactional
    public void initializeDefaults() {
        if (banners.count() != 0) return;
        String[][] defaults = {
                {"Một màn ảnh lớn.", "Ngàn điều để cảm.", "/images/dune-hero.jpg", "sand", "ĐIỆN ẢNH, THEO CÁCH CỦA BẠN"},
                {"Cùng nhau khám phá", "thế giới cảm xúc.", "/images/inside-hero.jpg", "blue", "MỘT CUỘC HẸN CHO CẢ GIA ĐÌNH"},
                {"Phim hay đang đợi.", "Hẹn bạn tại rạp.", "/images/kungfu-hero.jpg", "green", "CHỌN PHIM · CHỌN RẠP · CHỌN NIỀM VUI"}
        };
        for (int i = 0; i < defaults.length; i++) {
            HomepageBanner b = new HomepageBanner();
            b.setTitle(defaults[i][0]); b.setSubtitle(defaults[i][1]); b.setImage(defaults[i][2]);
            b.setTone(defaults[i][3]); b.setEyebrow(defaults[i][4]); b.setSortOrder(i); b.setBadge("P");
            b.setDescription("Một bộ phim, một cuộc hẹn, thật nhiều cảm xúc. Khám phá những câu chuyện đang chờ bạn tại BB Cinema.");
            banners.save(b);
        }
    }

    private HomepageBanner locked(Long id) {
        return banners.findByIdForUpdate(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy banner"));
    }
    private void requireVersion(HomepageBanner b, Long version) { if (version == null || !version.equals(b.getVersion())) throw conflict(); }
    private String trim(String value) { return value == null ? "" : value.trim(); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "Banner đã thay đổi. Hãy tải lại danh sách trước khi lưu"); }
    private BannerResponse response(HomepageBanner b) {
        return new BannerResponse(b.getId(), b.getVersion(), b.getTitle(), b.getSubtitle(), b.getEyebrow(), b.getDescription(),
                b.getImage(), b.getTone(), b.getMeta(), b.getBadge(), b.isActive(), b.getSortOrder(), b.getMovie() == null ? null : b.getMovie().getId());
    }
}
