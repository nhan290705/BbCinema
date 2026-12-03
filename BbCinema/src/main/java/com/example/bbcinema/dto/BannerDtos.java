package com.example.bbcinema.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public final class BannerDtos {
    private BannerDtos() {}

    public record BannerRequest(@PositiveOrZero Long version,
                                @NotBlank @Size(max = 80) String title,
                                @Size(max = 80) String subtitle,
                                @Size(max = 100) String eyebrow,
                                @Size(max = 180) String description,
                                @Size(max = 255) String image,
                                @NotBlank @Pattern(regexp = "sand|green|blue") String tone,
                                @Size(max = 140) String meta,
                                @Pattern(regexp = "P|K|T13|T16|T18") String badge,
                                @NotNull Boolean active,
                                @NotNull @Min(0) @Max(1000) Integer sortOrder,
                                @Positive Long movieId) {}

    public record BannerVersion(@NotNull @Positive Long id, @NotNull @PositiveOrZero Long version) {}
    public record ReorderRequest(@NotNull @Size(max = 1000) List<@NotNull @Valid BannerVersion> banners) {}

    public record BannerResponse(Long id, Long version, String title, String subtitle, String eyebrow,
                                 String description, String image, String tone, String meta, String badge,
                                 boolean active, int sortOrder, Long movieId) {}
}
