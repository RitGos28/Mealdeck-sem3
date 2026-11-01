package com.mealdeck.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** One stall's slice of a checkout. A cart spanning stalls becomes one Order
 * per stall (see OrderService), so vendor scoping stays a plain FK check.
 * Table is "orders", not "order": ORDER is a reserved SQL keyword and an
 * unquoted `order` table breaks DDL on both H2 and MySQL. */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Nullable in the schema only so ddl-auto=update can add the column to
     * a table that already has rows; OrderCodeBackfill fills those in at
     * startup, and every new order gets one in its constructor. */
    @Column(name = "public_code", length = OrderCode.LENGTH, unique = true)
    private String publicCode;

    @ManyToOne
    @JoinColumn(name = "stall_id", nullable = false)
    private Stall stall;

    /** Who placed it. Nullable only for orders from before ordering needed
     * a login; customerName/customerContact are a copy taken at checkout,
     * so the vendor's list doesn't change if the student edits their
     * account later. */
    @ManyToOne
    @JoinColumn(name = "student_id")
    private Student student;

    @Column(nullable = false)
    private String customerName;

    @Column(nullable = false)
    private String customerContact;

    /** One-way code of the student's email (EmailKeys), so the no-show
     * limit still counts this order after the account is deleted. Wiped
     * once the order is older than the no-show window. */
    @Column(length = 64)
    private String customerEmailKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PLACED;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    // Nullable only because orders placed before pickup slots existed have
    // none; every new order gets both (see OrderService.checkout).
    private LocalDate pickupDate;

    private LocalTime pickupTime;

    /** When the vendor marked it READY; the no-show countdown starts here. */
    private Instant readyAt;

    /** The pickup time the student chose, when the stall has since moved
     * the order to a later slot; null if never moved. */
    private LocalTime movedFrom;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
    }

    public Order(Stall stall, Student student, LocalDate pickupDate, LocalTime pickupTime) {
        this.publicCode = OrderCode.next();
        this.stall = stall;
        this.student = student;
        this.customerName = student.getName();
        // Phone is optional at sign-up; the Bennett email always works.
        this.customerContact = student.getPhone() != null ? student.getPhone() : student.getEmail();
        this.pickupDate = pickupDate;
        this.pickupTime = pickupTime;
    }

    public Long getId() {
        return id;
    }

    public String getPublicCode() {
        return publicCode;
    }

    public String getCustomerEmailKey() { return customerEmailKey; }
    public void setCustomerEmailKey(String customerEmailKey) { this.customerEmailKey = customerEmailKey; }

    public void setPublicCode(String publicCode) {
        this.publicCode = publicCode;
    }

    public Stall getStall() {
        return stall;
    }

    public Student getStudent() {
        return student;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerContact() {
        return customerContact;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getPickupDate() {
        return pickupDate;
    }

    public LocalTime getPickupTime() {
        return pickupTime;
    }

    public Instant getReadyAt() {
        return readyAt;
    }

    /** After checkout the student has GRACE to cancel; the stall only
     * sees the order once it's over. */
    public static final java.time.Duration GRACE = java.time.Duration.ofSeconds(10);

    public boolean inGrace(Instant now) {
        return status == OrderStatus.PLACED && createdAt.plus(GRACE).isAfter(now);
    }

    public Instant getSendsAt() {
        return createdAt.plus(GRACE);
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public LocalTime getMovedFrom() {
        return movedFrom;
    }

    /** The stall moves the order; the first time it chose is kept. */
    public void moveTo(LocalTime pickupTime) {
        if (movedFrom == null) movedFrom = this.pickupTime;
        this.pickupTime = pickupTime;
    }

    public void setReadyAt(Instant readyAt) {
        this.readyAt = readyAt;
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public void addItem(OrderItem item) {
        items.add(item);
    }
}
