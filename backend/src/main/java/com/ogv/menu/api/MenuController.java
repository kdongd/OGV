package com.ogv.menu.api;

import com.ogv.menu.api.MenuDto.*;
import com.ogv.menu.application.MenuService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MenuController {
    private final MenuService menus;

    @GetMapping("/menus")
    public List<PublicMenu> publicMenu(@RequestParam(defaultValue = "ko") @Pattern(regexp = "ko|en") String locale) {
        return menus.publicMenu("en".equals(locale));
    }

    @GetMapping("/admin/menus")
    public List<AdminMenu> adminMenu() {
        return menus.adminMenu();
    }

    @PostMapping("/admin/menus")
    @ResponseStatus(HttpStatus.CREATED)
    public MenuId create(@RequestBody @Valid MenuSettings settings) {
        return menus.create(settings);
    }

    @PutMapping("/admin/menus/{menuId}")
    public MenuSettings edit(@PathVariable @Positive long menuId, @RequestBody @Valid MenuSettings settings) {
        return menus.edit(menuId, settings);
    }
}
