package com.ogv.menu.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ogv.menu.domain.MenuItem;
import com.ogv.menu.domain.MenuItem.Availability;
import com.ogv.menu.domain.MenuItem.Category;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public final class MenuDto {
    private MenuDto() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MenuSettings(@NotBlank String name, String nameEn, @NotNull Category category,
                               @NotNull @PositiveOrZero Long priceKrw, @NotNull Availability availability) {
        public static MenuSettings of(MenuItem item) {
            return new MenuSettings(item.getName(), item.getNameEn(), item.getCategory(),
                    item.getPriceKrw(), item.getAvailability());
        }
    }

    public record PublicMenu(long menuId, String name, Category category, long priceKrw, Availability availability) {}
    public record AdminMenu(long menuId, MenuSettings settings) {}
    public record MenuId(long menuId) {}
}
