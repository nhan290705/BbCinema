package com.example.bbcinema.controller;

import com.example.bbcinema.enums.ApprovalStatus;
import com.example.bbcinema.enums.ProductCategory;
import com.example.bbcinema.enums.ProductStatus;
import com.example.bbcinema.model.fnb.Product;
import com.example.bbcinema.model.fnb.Promotion;
import com.example.bbcinema.repository.ProductRepository;
import com.example.bbcinema.repository.PromotionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/api/offers")
public class OffersController {
    public record ProductView(Long id, String sku, String name, String category, BigDecimal price,
                              String imageUrl, boolean isCombo) {}
    public record VoucherQuote(String code, String title, String discountType, BigDecimal discountValue,
                               BigDecimal discountAmount, BigDecimal maxDiscountAmount) {}

    private final ProductRepository products;
    private final PromotionRepository promotions;
    private final ObjectMapper mapper;

    public OffersController(ProductRepository products, PromotionRepository promotions, ObjectMapper mapper) {
        this.products = products; this.promotions = promotions; this.mapper = mapper;
    }

    @GetMapping("/catalog")
    public List<ProductView> catalog() {
        return products.findAll().stream()
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE && ((Boolean.TRUE.equals(product.getIsCombo())
                        && product.getCategory() == ProductCategory.COMBO) || product.getCategory() == ProductCategory.SERVICE))
                .map(product -> new ProductView(product.getId(), product.getSku(), product.getName(),
                        product.getCategory().name(), product.getPrice(), product.getImageUrl(), Boolean.TRUE.equals(product.getIsCombo())))
                .toList();
    }

    @GetMapping("/validate")
    public VoucherQuote validate(@RequestParam String code, @RequestParam BigDecimal subtotal,
                                 @RequestParam(required = false) Long cinemaId) {
        if (code.isBlank() || subtotal.signum() < 0) throw invalid("Nhập mã ưu đãi hợp lệ.");
        Promotion promotion = promotions.findByPromoCodeIgnoreCase(code.trim())
                .orElseThrow(() -> invalid("Mã ưu đãi không tồn tại."));
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        if (promotion.getApprovalStatus() != ApprovalStatus.APPROVED || now.isBefore(promotion.getStartDate())
                || !now.isBefore(promotion.getEndDate()) || (promotion.getUsageLimit() != null
                && promotion.getUsedCount() >= promotion.getUsageLimit())) throw invalid("Mã ưu đãi đã hết hạn hoặc hết lượt.");
        if (promotion.getConditionsJson() != null) {
            try {
                var conditions = mapper.readTree(promotion.getConditionsJson());
                if (!conditions.isObject()) throw invalid("Điều kiện ưu đãi không hợp lệ.");
                var fields = conditions.fieldNames();
                while (fields.hasNext()) {
                    String field = fields.next();
                    if (!List.of("minimumSubtotal", "cinemaId").contains(field)) throw invalid("Mã ưu đãi chưa hỗ trợ đặt vé trực tuyến.");
                }
                var minimum = conditions.path("minimumSubtotal");
                if (minimum.isNumber() && subtotal.compareTo(minimum.decimalValue()) < 0) throw invalid("Đơn chưa đạt giá trị tối thiểu của mã ưu đãi.");
                if (conditions.has("cinemaId") && (cinemaId == null || conditions.path("cinemaId").asLong() != cinemaId)) throw invalid("Mã ưu đãi không áp dụng tại rạp này.");
            } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                throw invalid("Điều kiện ưu đãi không hợp lệ.");
            }
        }
        BigDecimal amount = switch (promotion.getDiscountType()) {
            case "PERCENTAGE" -> subtotal.multiply(promotion.getDiscountValue()).movePointLeft(2).setScale(0, RoundingMode.DOWN);
            case "FIXED_AMOUNT" -> promotion.getDiscountValue();
            default -> throw invalid("Loại mã ưu đãi chưa được hỗ trợ.");
        };
        if (promotion.getMaxDiscountAmount() != null) amount = amount.min(promotion.getMaxDiscountAmount());
        amount = amount.max(BigDecimal.ZERO).min(subtotal);
        return new VoucherQuote(promotion.getPromoCode(), promotion.getTitle(), promotion.getDiscountType(),
                promotion.getDiscountValue(), amount, promotion.getMaxDiscountAmount());
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
