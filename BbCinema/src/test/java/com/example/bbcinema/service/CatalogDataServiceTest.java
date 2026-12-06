package com.example.bbcinema.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CatalogDataServiceTest {
    private static final Set<String> RATINGS = Set.of("P", "K", "T13", "T16", "T18");

    @Test
    void everyFilmIsCompleteAndHasItsPosterCard() {
        Set<String> slugs = new HashSet<>(), titles = new HashSet<>();
        for (var film : CatalogDataService.FILMS) {
            assertTrue(slugs.add(film.slug()), film.slug());
            assertTrue(titles.add(film.title().toLowerCase()), film.title());
            assertTrue(RATINGS.contains(film.age()), film.title());
            assertTrue(film.minutes() > 0 && film.minutes() <= 600, film.title());
            assertFalse(film.director().isBlank());
            assertFalse(film.cast().isBlank());
            assertFalse(film.genres().isEmpty());
            assertTrue(film.slug().matches("[a-z0-9-]+"), film.slug());
            assertTrue(Files.isRegularFile(Path.of("src/main/resources/static", CatalogDataService.poster(film))), film.slug());
            // An official upload of a specific video, stored the way admins' trailer links are stored.
            assertTrue(film.trailer().matches("https://www\\.youtube\\.com/watch\\?v=[A-Za-z0-9_-]{11}"), film.title());
            assertEquals(film.trailer(), MovieTrailerSupport.normalize(film.trailer()), film.title());
        }
        assertEquals(10, CatalogDataService.FILMS.size());
    }

    @Test
    void branchesAndMenuAreUniqueAndCombosOnlyUseEarlierItems() {
        Set<String> names = new HashSet<>();
        CatalogDataService.BRANCHES.forEach(branch -> assertTrue(names.add(branch.name()), branch.name()));
        Set<String> skus = new HashSet<>();
        for (var item : CatalogDataService.MENU) {
            item.parts().keySet().forEach(part -> assertTrue(skus.contains(part), item.sku() + " uses " + part));
            assertTrue(skus.add(item.sku()), item.sku());
            assertTrue(item.price() > 0);
        }
    }

    @Test
    void everyMenuItemHasItsPhotoAndOffMenuSnacksAreOnTheMenu() {
        Set<String> skus = new HashSet<>();
        for (var item : CatalogDataService.MENU) {
            skus.add(item.sku());
            String image = CatalogDataService.MENU_IMAGES.get(item.sku());
            assertNotNull(image, item.sku());
            assertTrue(Files.isRegularFile(Path.of("src/main/resources/static", image)), image);
        }
        assertTrue(skus.containsAll(CatalogDataService.OFF_MENU));
    }

    @Test
    void ticketPricesFollowTimeOfDayAndWeekend() {
        assertEquals(new BigDecimal("65000"), new TicketPricing().standardPrice(LocalDateTime.of(2026, 12, 5, 9, 0), "2D"));
        assertEquals(new BigDecimal("80000"), new TicketPricing().standardPrice(LocalDateTime.of(2026, 12, 8, 19, 0), "2D"));  // Tuesday
        assertEquals(new BigDecimal("95000"), new TicketPricing().standardPrice(LocalDateTime.of(2026, 12, 4, 19, 0), "2D"));  // Friday
        assertEquals(new BigDecimal("95000"), new TicketPricing().standardPrice(LocalDateTime.of(2026, 12, 6, 12, 0), "2D"));  // Sunday noon
    }

    @Test
    void showStartsAreRoundedUpToFiveMinutes() {
        assertEquals(LocalDateTime.of(2026, 12, 4, 11, 25), CatalogDataService.roundUp(LocalDateTime.of(2026, 12, 4, 11, 21)));
        assertEquals(LocalDateTime.of(2026, 12, 4, 11, 20), CatalogDataService.roundUp(LocalDateTime.of(2026, 12, 4, 11, 20)));
    }
}
