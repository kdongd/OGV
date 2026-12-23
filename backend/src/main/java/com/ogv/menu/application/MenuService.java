package com.ogv.menu.application;

import com.ogv.common.ApiException;
import com.ogv.menu.api.MenuDto.*;
import com.ogv.menu.domain.MenuItem;
import com.ogv.menu.persistence.MenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuService {
    private final MenuRepository menus;

    public List<PublicMenu> publicMenu(boolean english) {
        return menus.findByAvailabilityNotOrderById(MenuItem.Availability.HIDDEN).stream()
                .map(item -> new PublicMenu(item.getId(), item.displayName(english), item.getCategory(),
                        item.getPriceKrw(), item.getAvailability()))
                .toList();
    }

    public List<AdminMenu> adminMenu() {
        return menus.findAllByOrderById().stream()
                .map(item -> new AdminMenu(item.getId(), MenuSettings.of(item)))
                .toList();
    }

    @Transactional
    public MenuId create(MenuSettings input) {
        MenuItem item = new MenuItem(input.name(), input.nameEn(), input.category(),
                input.priceKrw(), input.availability());
        return new MenuId(menus.save(item).getId());
    }

    @Transactional
    public MenuSettings edit(long id, MenuSettings input) {
        MenuItem item = menus.findById(id).orElseThrow(ApiException::notFound);
        item.update(input.name(), input.nameEn(), input.category(), input.priceKrw(), input.availability());
        return MenuSettings.of(item);
    }
}
