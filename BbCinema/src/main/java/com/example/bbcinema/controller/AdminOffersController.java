package com.example.bbcinema.controller;

import com.example.bbcinema.enums.ProductCategory;
import com.example.bbcinema.enums.ProductStatus;
import com.example.bbcinema.model.fnb.Product;
import com.example.bbcinema.model.fnb.Promotion;
import com.example.bbcinema.model.fnb.CinemaInventory;
import com.example.bbcinema.repository.CinemaRepository;
import com.example.bbcinema.repository.CinemaInventoryRepository;
import com.example.bbcinema.repository.ProductRepository;
import com.example.bbcinema.repository.PromotionRepository;
import com.example.bbcinema.service.MoviePosterStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/admin/offers")
public class AdminOffersController {
    public record ProductInput(@NotBlank @Size(max=50) String sku, @NotBlank @Size(max=150) String name,
        @NotNull ProductCategory category, @NotNull @DecimalMin("0") BigDecimal price,
        @Size(max=500) String imageUrl, @NotNull Boolean isCombo, @NotNull ProductStatus status) {}
    public record VoucherInput(@NotBlank @Size(max=50) String promoCode, @NotBlank @Size(max=200) String title,
        @NotBlank String discountType, @NotNull @DecimalMin("0.01") BigDecimal discountValue,
        @DecimalMin("0") BigDecimal maxDiscountAmount, @NotNull LocalDateTime startDate,
        @NotNull LocalDateTime endDate, @Positive Integer usageLimit) {}
    private final ProductRepository products; private final PromotionRepository promotions;
    private final CinemaRepository cinemas; private final CinemaInventoryRepository inventory;
    private final MoviePosterStorage images;
    public AdminOffersController(ProductRepository products, PromotionRepository promotions, CinemaRepository cinemas, CinemaInventoryRepository inventory, MoviePosterStorage images) { this.products=products; this.promotions=promotions; this.cinemas=cinemas; this.inventory=inventory; this.images=images; }
    @GetMapping("/products") public List<Product> products() { return products.findAll(); }
    @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED) @Transactional public Product create(@Valid @RequestBody ProductInput b) {
        String sku = b.sku().trim();
        if (products.findAll().stream().anyMatch(item -> item.getSku().equalsIgnoreCase(sku))) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT,"Mã sản phẩm đã tồn tại.");
        Product product=new Product(); product.setSku(sku); product.setName(b.name().trim()); product.setCategory(b.category()); product.setPrice(b.price()); product.setImageUrl(b.imageUrl()); product.setIsCombo(b.isCombo()); product.setStatus(b.status());
        Product saved=products.save(product);
        var rows=cinemas.findAll().stream().map(cinema -> { var item=new CinemaInventory(); item.setCinema(cinema); item.setProduct(saved); item.setStockQuantity(100); item.setSaleStatus("AVAILABLE"); return item; }).toList();
        inventory.saveAll(rows); return saved;
    }
    @PutMapping("/products/{id}") public Product update(@PathVariable Long id,@Valid @RequestBody ProductInput b) {
        Product p=products.findById(id).orElseThrow();
        String sku = b.sku().trim();
        if (!p.getSku().equalsIgnoreCase(sku) && products.findAll().stream().anyMatch(item -> !item.getId().equals(id) && item.getSku().equalsIgnoreCase(sku))) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT,"Mã sản phẩm đã tồn tại.");
        p.setSku(sku);p.setName(b.name().trim());p.setCategory(b.category());p.setPrice(b.price());p.setImageUrl(b.imageUrl());p.setIsCombo(b.isCombo());p.setStatus(b.status());return products.save(p);
    }
    /** Same as create/update, but with an image file chosen on the admin's computer (part "image"). */
    @PostMapping(value="/products", consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED) @Transactional
    public Product createWithImage(@Valid @RequestPart("product") ProductInput b, @RequestPart(value="image", required=false) MultipartFile image) { return create(withImage(b, image)); }
    @PutMapping(value="/products/{id}", consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Transactional
    public Product updateWithImage(@PathVariable Long id, @Valid @RequestPart("product") ProductInput b, @RequestPart(value="image", required=false) MultipartFile image) { return update(id, withImage(b, image)); }
    /** Stores the image like movie posters and banners do (JPG/PNG, max 5 MB) and removes it again if saving fails. */
    private ProductInput withImage(ProductInput b, MultipartFile image) {
        if (image == null) return b;
        String url = images.store(image);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) { if (status != STATUS_COMMITTED) images.deleteCreated(url); }
            });
        }
        return new ProductInput(b.sku(), b.name(), b.category(), b.price(), url, b.isCombo(), b.status());
    }
    @GetMapping("/vouchers") public List<Promotion> vouchers() { return promotions.findAll(); }
    @PostMapping("/vouchers") @ResponseStatus(HttpStatus.CREATED) public Promotion voucher(@Valid @RequestBody VoucherInput b) {
        String code = b.promoCode().trim().toUpperCase(Locale.ROOT);
        String type = b.discountType().trim().toUpperCase(Locale.ROOT);
        if(!b.endDate().isAfter(b.startDate()) || !(type.equals("PERCENTAGE")||type.equals("FIXED_AMOUNT"))) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Kiểm tra loại giảm giá và thời hạn voucher.");
        if (type.equals("PERCENTAGE") && b.discountValue().compareTo(new BigDecimal("100")) > 0) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Phần trăm giảm giá không được vượt quá 100%.");
        if (promotions.findByPromoCodeIgnoreCase(code).isPresent()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT,"Mã voucher đã tồn tại.");
        Promotion p=new Promotion();p.setPromoCode(code);p.setTitle(b.title().trim());p.setDiscountType(type);p.setDiscountValue(b.discountValue());p.setMaxDiscountAmount(b.maxDiscountAmount());p.setStartDate(b.startDate());p.setEndDate(b.endDate());p.setUsageLimit(b.usageLimit());p.setApprovalStatus(com.example.bbcinema.enums.ApprovalStatus.APPROVED);p.setConditionsJson("{}");return promotions.save(p);
    }
}
