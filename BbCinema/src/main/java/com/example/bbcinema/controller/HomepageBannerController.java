package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BannerDtos.BannerResponse;
import com.example.bbcinema.service.HomepageBannerService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Tag(name = "Banner trang chủ")
public class HomepageBannerController {
    private final HomepageBannerService service;
    public HomepageBannerController(HomepageBannerService service) { this.service = service; }
    @GetMapping("/api/banners")
    public ResponseEntity<List<BannerResponse>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(false));
    }
}
