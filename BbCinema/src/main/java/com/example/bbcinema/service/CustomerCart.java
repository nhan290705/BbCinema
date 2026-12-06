package com.example.bbcinema.service;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.booking.OrderProduct;
import com.example.bbcinema.model.fnb.CinemaInventory;
import com.example.bbcinema.model.fnb.Promotion;
import com.example.bbcinema.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class CustomerCart {
    private final CinemaInventoryRepository stock;
    private final PromotionRepository promotions;
    private final OrderProductRepository products;
    private final ObjectMapper mapper;

    public CustomerCart(CinemaInventoryRepository stock, PromotionRepository promotions,
                        OrderProductRepository products, ObjectMapper mapper) {
        this.stock = stock;
        this.promotions = promotions;
        this.products = products;
        this.mapper = mapper;
    }

    List<MenuItem> menu(Long cinemaId) {
        return stock.findByCinemaIdOrderByProductId(cinemaId).stream().filter(CustomerCart::onSale)
                .map(i -> new MenuItem(i.getProduct().getId(), i.getProduct().getName(),
                        i.getProduct().getCategory().name(), i.getProduct().getPrice(), i.getStockQuantity(),
                        i.getProduct().getImageUrl())).toList();
    }

    record Selection(Quote quote, Promotion promotion, List<CinemaInventory> inventory) {}

    Selection price(Long cinemaId, CartInput input, BigDecimal tickets, LocalDateTime now, boolean reserve) {
        Map<Long, Integer> quantities = new TreeMap<>();
        if (input != null && input.quantities() != null) {
            input.quantities().forEach((id, quantity) -> { if (quantity > 0) quantities.put(id, quantity); });
        }
        String code = input == null || input.promo() == null ? "" : input.promo().trim();
        Promotion promotion = code.isEmpty() ? null : (reserve ? promotions.lockByCode(code) :
                promotions.findByPromoCodeIgnoreCase(code)).orElseThrow(() -> invalid("Mã ưu đãi không tồn tại"));
        List<CinemaInventory> inventory = quantities.isEmpty() ? List.of() : reserve
                ? stock.lockStock(cinemaId, quantities.keySet())
                : stock.findByCinemaIdOrderByProductId(cinemaId);
        Map<Long, CinemaInventory> items = inventory.stream()
                .collect(Collectors.toMap(i -> i.getProduct().getId(), Function.identity()));
        List<ProductLine> lines = quantities.entrySet().stream().map(entry -> {
            var item = items.get(entry.getKey());
            int quantity = entry.getValue();
            if (item == null || !onSale(item) || item.getStockQuantity() < quantity) {
                throw invalid("Số lượng bắp nước không còn đủ. Vui lòng chọn lại");
            }
            var product = item.getProduct();
            return new ProductLine(product.getId(), product.getName(), quantity, product.getPrice(),
                    product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        }).toList();
        BigDecimal snacks = lines.stream().map(ProductLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = tickets.add(snacks);
        BigDecimal discount = promotion == null ? BigDecimal.ZERO : discount(promotion, now, subtotal, cinemaId);
        return new Selection(new Quote(tickets, snacks, discount, subtotal.subtract(discount), lines), promotion, inventory);
    }

    void reserve(Order order, Selection selection) {
        if (selection.promotion() != null) {
            var promo = selection.promotion();
            promo.setUsedCount(promo.getUsedCount() + 1);
        }
        var byId = selection.inventory().stream()
                .collect(Collectors.toMap(i -> i.getProduct().getId(), Function.identity()));
        for (var line : selection.quote().products()) {
            var item = byId.get(line.id());
            item.setStockQuantity(item.getStockQuantity() - line.quantity());
            OrderProduct row = new OrderProduct();
            row.setOrder(order);
            row.setProduct(item.getProduct());
            row.setItemName(line.name());
            row.setQuantity(line.quantity());
            row.setUnitPrice(line.unitPrice());
            row.setTotalPrice(line.total());
            products.save(row);
        }
    }

    void release(Order order) { release(order, true); }

    /** Gives back the voucher use and, with {@code restock}, the products (not when they were already handed over). */
    void release(Order order, boolean restock) {
        if (order.getPromotion() != null) {
            promotions.lockById(order.getPromotion().getId()).ifPresent(p -> p.setUsedCount(Math.max(0, p.getUsedCount() - 1)));
        }
        if (!restock) return;
        var quantities = products.findByOrderIdOrderById(order.getId()).stream()
                .collect(Collectors.toMap(p -> p.getProduct().getId(), OrderProduct::getQuantity, Integer::sum));
        if (!quantities.isEmpty()) {
            stock.lockStock(order.getCinema().getId(), quantities.keySet()).forEach(item ->
                    item.setStockQuantity(item.getStockQuantity() + quantities.get(item.getProduct().getId())));
        }
    }

    List<ProductLine> lines(Order order) {
        return products.findByOrderIdOrderById(order.getId()).stream().map(p -> new ProductLine(
                p.getProduct().getId(), p.getItemName() == null ? p.getProduct().getName() : p.getItemName(),
                p.getQuantity(), p.getUnitPrice(), p.getTotalPrice())).toList();
    }

    private BigDecimal discount(Promotion p, LocalDateTime now, BigDecimal subtotal, Long cinemaId) {
        if (p.getApprovalStatus() != ApprovalStatus.APPROVED || now.isBefore(p.getStartDate()) ||
                !now.isBefore(p.getEndDate()) || (p.getUsageLimit() != null && p.getUsedCount() >= p.getUsageLimit())) {
            throw invalid("Mã ưu đãi đã hết hạn hoặc hết lượt");
        }
        if (p.getConditionsJson() != null) {
            try {
                var conditions = mapper.readTree(p.getConditionsJson());
                if (!conditions.isObject()) throw invalid("Điều kiện ưu đãi không hợp lệ");
                var names = conditions.fieldNames();
                while (names.hasNext()) {
                    String name = names.next();
                    if (!List.of("minimumSubtotal", "cinemaId").contains(name)) {
                        throw invalid("Mã ưu đãi chưa hỗ trợ đặt vé trực tuyến");
                    }
                }
                var minimum = conditions.path("minimumSubtotal");
                if (minimum.isNumber() && subtotal.compareTo(minimum.decimalValue()) < 0) {
                    throw invalid("Đơn chưa đạt giá trị tối thiểu của mã ưu đãi");
                }
                if (conditions.has("cinemaId") && conditions.path("cinemaId").asLong() != cinemaId) {
                    throw invalid("Mã ưu đãi không áp dụng tại rạp này");
                }
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw invalid("Điều kiện ưu đãi không hợp lệ");
            }
        }
        BigDecimal value = switch (p.getDiscountType()) {
            case "PERCENTAGE" -> subtotal.multiply(p.getDiscountValue()).movePointLeft(2).setScale(0, RoundingMode.DOWN);
            case "FIXED_AMOUNT" -> p.getDiscountValue();
            default -> throw invalid("Mã ưu đãi chưa hỗ trợ đặt vé trực tuyến");
        };
        if (p.getMaxDiscountAmount() != null) value = value.min(p.getMaxDiscountAmount());
        return value.max(BigDecimal.ZERO).min(subtotal);
    }

    private static boolean onSale(CinemaInventory i) {
        return i.getProduct().getStatus() == ProductStatus.ACTIVE && "AVAILABLE".equals(i.getSaleStatus());
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
