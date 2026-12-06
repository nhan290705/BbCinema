package com.example.bbcinema;

import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.controller.AdminOffersController;
import com.example.bbcinema.controller.ApiExceptionHandler;
import com.example.bbcinema.controller.MoviePosterController;
import com.example.bbcinema.enums.ProductCategory;
import com.example.bbcinema.enums.ProductStatus;
import com.example.bbcinema.model.fnb.Product;
import com.example.bbcinema.repository.CinemaInventoryRepository;
import com.example.bbcinema.repository.CinemaRepository;
import com.example.bbcinema.repository.ProductRepository;
import com.example.bbcinema.repository.PromotionRepository;
import com.example.bbcinema.security.SecurityConfig;
import com.example.bbcinema.service.MoviePosterStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Admin "Combo và dịch vụ": the product image can be a file chosen on the admin's computer. */
@SpringJUnitConfig(AdminOffersImageTest.Config.class)
@WebAppConfiguration
class AdminOffersImageTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, PasswordConfig.class, AdminOffersController.class, MoviePosterController.class, ApiExceptionHandler.class})
    static class Config {
        static Path imageDirectory;
        @Bean MoviePosterStorage images() throws IOException {
            imageDirectory = Files.createTempDirectory("bbcinema-product-image-");
            return new MoviePosterStorage(imageDirectory.toString());
        }
        @Bean ProductRepository products() { return mock(ProductRepository.class); }
        @Bean PromotionRepository promotions() { return mock(PromotionRepository.class); }
        @Bean CinemaRepository cinemas() { return mock(CinemaRepository.class); }
        @Bean CinemaInventoryRepository inventory() { return mock(CinemaInventoryRepository.class); }
        @Bean ObjectMapper mapper() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean UserDetailsService users() { return new InMemoryUserDetailsManager(); }
    }

    @Autowired WebApplicationContext context;
    @Autowired ProductRepository products;
    @Autowired CinemaRepository cinemas;
    @Autowired ObjectMapper mapper;
    @Autowired MoviePosterStorage images;
    private final List<String> created = new ArrayList<>();
    MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(products, cinemas);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(products.findAll()).thenReturn(List.of());
        when(cinemas.findAll()).thenReturn(List.of());
        when(products.save(any(Product.class))).thenAnswer(call -> call.getArgument(0));
    }

    @AfterEach
    void removeTestImages() { created.forEach(images::deleteCreated); }

    @AfterAll
    static void removeEmptyTestDirectory() throws IOException { if (Config.imageDirectory != null) Files.deleteIfExists(Config.imageDirectory); }

    @Test
    void newProductWithChosenFileGetsTheStoredImage() throws Exception {
        String json = mvc.perform(multipart("/api/admin/offers/products").file(productPart("Combo Mới", "")).file(imagePart("combo.jpg", "image/jpeg"))
                        .with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = mapper.readTree(json).path("imageUrl").asText();
        created.add(url);
        assertTrue(url.matches("/uploads/posters/[a-f0-9]{32}\\.jpg"), url);
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG));
    }

    @Test
    void editingWithChosenFileReplacesTheImageAndKeepsOtherFields() throws Exception {
        Product existing = new Product();
        existing.setId(10L); existing.setSku("COMBO-01"); existing.setName("Combo cũ"); existing.setCategory(ProductCategory.COMBO);
        existing.setPrice(new BigDecimal("99000")); existing.setImageUrl("/images/fnb/combo-couple.jpg"); existing.setStatus(ProductStatus.ACTIVE);
        when(products.findById(10L)).thenReturn(Optional.of(existing));

        mvc.perform(multipart(HttpMethod.PUT, "/api/admin/offers/products/10").file(productPart("Combo Đổi Ảnh", "/images/fnb/combo-couple.jpg"))
                        .file(imagePart("moi.png", "image/png")).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk());
        created.add(existing.getImageUrl());
        assertTrue(existing.getImageUrl().matches("/uploads/posters/[a-f0-9]{32}\\.png"), existing.getImageUrl());
        assertEquals("Combo Đổi Ảnh", existing.getName());
    }

    @Test
    void onlyJpgOrPngFromAnAdminIsAccepted() throws Exception {
        var text = new MockMultipartFile("image", "menu.txt", "text/plain", "không phải ảnh".getBytes());
        mvc.perform(multipart("/api/admin/offers/products").file(productPart("Combo Mới", "")).file(text)
                        .with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/offers/products").file(productPart("Combo Mới", "")).file(imagePart("a.jpg", "image/jpeg"))
                        .with(user("staff").roles("STAFF")).with(csrf()))
                .andExpect(status().isForbidden());
        verify(products, never()).save(any(Product.class));
        try (var files = Files.list(Config.imageDirectory)) { assertEquals(0, files.count()); }
    }

    @Test
    void savingWithoutAFileStillUsesTheTypedAddress() throws Exception {
        String json = mvc.perform(post("/api/admin/offers/products").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(body("Combo Mới", "/images/fnb/combo-solo.jpg")))
                        .with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertEquals("/images/fnb/combo-solo.jpg", mapper.readTree(json).path("imageUrl").asText());
    }

    private Map<String, Object> body(String name, String imageUrl) {
        return Map.of("sku", "COMBO-01", "name", name, "category", "COMBO", "price", 99000,
                "imageUrl", imageUrl, "isCombo", true, "status", "ACTIVE");
    }

    private MockMultipartFile productPart(String name, String imageUrl) throws Exception {
        return new MockMultipartFile("product", "product.json", "application/json", mapper.writeValueAsBytes(body(name, imageUrl)));
    }

    private static MockMultipartFile imagePart(String name, String type) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), type.endsWith("png") ? "png" : "jpeg", bytes);
        return new MockMultipartFile("image", name, type, bytes.toByteArray());
    }
}
