package com.ogv.menu.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "menu_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuItem {
    public enum Category { ALCOHOL, DRINK, FOOD, OTHER }
    public enum Availability { ON_SALE, SOLD_OUT, HIDDEN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String nameEn;
    @Enumerated(EnumType.STRING)
    private Category category;
    private long priceKrw;
    @Enumerated(EnumType.STRING)
    private Availability availability;

    public MenuItem(String name, String nameEn, Category category, long priceKrw, Availability availability) {
        update(name, nameEn, category, priceKrw, availability);
    }

    public void update(String name, String nameEn, Category category, long priceKrw, Availability availability) {
        this.name = name.strip();
        this.nameEn = nameEn == null || nameEn.isBlank() ? null : nameEn.strip();
        this.category = category;
        this.priceKrw = priceKrw;
        this.availability = availability;
    }

    public String displayName(boolean english) {
        return english && nameEn != null ? nameEn : name;
    }
}
