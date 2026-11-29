-- Where a family files a grocery item. When someone moves an item to an aisle by hand,
-- the item (amounts dropped, lowercased) is remembered here, and the next time it is
-- added it goes to that aisle on its own. Deleting the aisle forgets it.
CREATE TABLE grocery_aisle_memory (
    family_id UUID NOT NULL,
    item_key VARCHAR(100) NOT NULL,
    category_id UUID NOT NULL,
    PRIMARY KEY (family_id, item_key),
    CONSTRAINT fk_grocery_aisle_memory_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_grocery_aisle_memory_category
        FOREIGN KEY (category_id) REFERENCES list_category(id) ON DELETE CASCADE
);
