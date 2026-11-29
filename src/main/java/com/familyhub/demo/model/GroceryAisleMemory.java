package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

/** The aisle a family last moved a grocery item to by hand, keyed by the item without its amount. */
@Entity
@Table(name = "grocery_aisle_memory")
@Getter
@Setter
public class GroceryAisleMemory {

    @EmbeddedId
    private Key id;

    @ManyToOne
    @JoinColumn(name = "category_id", nullable = false)
    private ListCategory category;

    /** Family and item key together. */
    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        @Column(name = "family_id")
        private UUID familyId;

        @Column(name = "item_key", length = 100)
        private String itemKey;
    }
}
