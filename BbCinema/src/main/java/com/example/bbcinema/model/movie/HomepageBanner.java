package com.example.bbcinema.model.movie;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "homepage_banners", indexes = @Index(name = "idx_home_banner_display", columnList = "deleted,active,sort_order"))
@Getter @Setter @NoArgsConstructor
public class HomepageBanner {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    @Column(nullable = false, length = 80)
    private String title;
    @Column(length = 80)
    private String subtitle;
    @Column(length = 100)
    private String eyebrow;
    @Column(length = 180)
    private String description;
    @Column(nullable = false, length = 255)
    private String image;
    @Column(nullable = false, length = 10)
    private String tone = "green";
    @Column(length = 140)
    private String meta;
    @Column(length = 10)
    private String badge;
    @Column(nullable = false)
    private boolean active = true;
    @Column(nullable = false)
    private boolean deleted;
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movie_id")
    private Movie movie;
}
