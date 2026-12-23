package com.mealdeck.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;

@Entity
public class MenuItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "stall_id", nullable = false)
    private Stall stall;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private BigDecimal price;

    private boolean veg = true;

    @Column(nullable = false)
    private boolean available = true;

    @Column(nullable = false)
    private int reportCount = 0;

    private String image;

    /** Free-text group on the menu ("Kathi Rolls", "Cold Beverages"); null = none. */
    @Column(length = 40)
    private String category;

    /** Free choices, "Name=option1|option2" per line (see MenuChoices); null when none. */
    @Column(length = 1500)
    private String choices;

    /** Deleted by the stall, but on past orders, which still need its name:
     * it's off the menu for good. Nullable for rows older than the column;
     * null means not archived. Stall.menuItems leaves archived dishes out. */
    private Boolean archived;

    protected MenuItem() {
    }

    public MenuItem(Stall stall, String name, BigDecimal price, boolean veg) {
        this.stall = stall;
        this.name = name;
        this.price = price;
        this.veg = veg;
    }

    public Long getId() {
        return id;
    }

    public Stall getStall() {
        return stall;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public boolean isVeg() {
        return veg;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public int getReportCount() {
        return reportCount;
    }

    public void setReportCount(int reportCount) {
        this.reportCount = reportCount;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public void setVeg(boolean veg) {
        this.veg = veg;
    }

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public boolean isArchived() {
        return Boolean.TRUE.equals(archived);
    }

    public void archive() {
        this.archived = true;
        this.available = false;
    }

    public String getChoices() {
        return choices;
    }

    public void setChoices(String choices) {
        this.choices = choices;
    }
}
