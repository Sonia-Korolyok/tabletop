-- Support quantity ranges (e.g. "2-3 cloves of garlic" or "чеснок - 2-3 зубчика")
-- so both bounds scale when the user changes servings.
ALTER TABLE recipe_ingredients
    ADD COLUMN quantity_max NUMERIC(10, 3) CHECK (quantity_max > 0);
