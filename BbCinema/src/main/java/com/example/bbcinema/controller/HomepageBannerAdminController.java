package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BannerDtos.*;
import com.example.bbcinema.service.HomepageBannerService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/admin/banners")
@Tag(name = "Quản lý banner trang chủ (Admin)")
public class HomepageBannerAdminController {
    private final HomepageBannerService service;
    public HomepageBannerAdminController(HomepageBannerService service) { this.service = service; }

    @GetMapping public List<BannerResponse> list() { return service.list(true); }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE) @ResponseStatus(HttpStatus.CREATED)
    public BannerResponse create(@Valid @RequestBody BannerRequest body) { return service.create(body, null); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
    public BannerResponse upload(@Valid @RequestPart("banner") BannerRequest body,
                                @RequestPart(value = "image", required = false) MultipartFile image) { return service.create(body, image); }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public BannerResponse update(@PathVariable Long id, @Valid @RequestBody BannerRequest body) { return service.update(id, body, null); }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BannerResponse uploadUpdate(@PathVariable Long id, @Valid @RequestPart("banner") BannerRequest body,
                                      @RequestPart(value = "image", required = false) MultipartFile image) { return service.update(id, body, image); }

    @PutMapping("/order") public List<BannerResponse> reorder(@Valid @RequestBody ReorderRequest body) { return service.reorder(body); }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @RequestParam Long version) { service.delete(id, version); }
}
